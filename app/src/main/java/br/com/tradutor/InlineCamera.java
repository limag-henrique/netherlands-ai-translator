package br.com.tradutor;

import android.util.Size;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewParent;
import androidx.activity.ComponentActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.core.UseCaseGroup;
import androidx.camera.core.ZoomState;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import java.io.File;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

final class InlineCamera implements AutoCloseable {
    final PreviewView view;
    private final ComponentActivity activity;
    private final Executor main;
    private final ScaleGestureDetector zoomDetector;
    private ProcessCameraProvider provider;
    private Preview preview;
    private ImageCapture capture;
    private Camera boundCamera;
    private float currentZoomRatio = 1f;
    private boolean scaling;
    private volatile boolean closed;

    InlineCamera(ComponentActivity activity) {
        this.activity = activity;
        main = ContextCompat.getMainExecutor(activity);
        view = new PreviewView(activity);
        view.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        view.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);

        zoomDetector = new ScaleGestureDetector(activity, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                Camera active = boundCamera;
                if (active == null || closed) return false;
                ZoomState state = active.getCameraInfo().getZoomState().getValue();
                if (state != null) currentZoomRatio = state.getZoomRatio();
                scaling = true;
                requestParentDisallow(true);
                return true;
            }

            @Override public boolean onScale(ScaleGestureDetector detector) {
                Camera active = boundCamera;
                if (active == null || closed) return false;
                ZoomState state = active.getCameraInfo().getZoomState().getValue();
                if (state == null) return false;
                float next = Math.max(state.getMinZoomRatio(),
                    Math.min(state.getMaxZoomRatio(), currentZoomRatio * detector.getScaleFactor()));
                if (Math.abs(next - currentZoomRatio) > 0.002f) {
                    currentZoomRatio = next;
                    active.getCameraControl().setZoomRatio(next);
                }
                return true;
            }

            @Override public void onScaleEnd(ScaleGestureDetector detector) {
                scaling = false;
            }
        });
        zoomDetector.setQuickScaleEnabled(false);
        view.setOnTouchListener((v, event) -> {
            if (closed) return false;
            int action = event.getActionMasked();
            if (event.getPointerCount() > 1 || action == MotionEvent.ACTION_POINTER_DOWN || scaling) {
                requestParentDisallow(true);
            }
            zoomDetector.onTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                scaling = false;
                requestParentDisallow(false);
            }
            return true;
        });
    }

    private void requestParentDisallow(boolean disallow) {
        ViewParent parent = view.getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(disallow);
    }

    void open(Consumer<Boolean> ready, Consumer<Exception> failure) {
        var pending = ProcessCameraProvider.getInstance(activity);
        pending.addListener(() -> {
            if (closed) return;
            try {
                provider = pending.get();
                preview = new Preview.Builder().build();
                preview.setSurfaceProvider(view.getSurfaceProvider());

                ResolutionSelector capRes = new ResolutionSelector.Builder()
                    .setResolutionStrategy(new ResolutionStrategy(new Size(1920, 1440),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build();
                capture = new ImageCapture.Builder().setResolutionSelector(capRes)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build();

                bind(ready, failure);
            } catch (Exception error) {
                failure.accept(error);
            }
        }, main);
    }

    private void bind(Consumer<Boolean> ready, Consumer<Exception> failure) {
        if (closed) return;
        var viewport = view.getViewPort();
        if (viewport == null) {
            view.addOnLayoutChangeListener(new android.view.View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(android.view.View changed, int left, int top, int right, int bottom,
                                                     int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    changed.removeOnLayoutChangeListener(this);
                    bind(ready, failure);
                }
            });
            return;
        }
        try {
            boundCamera = provider.bindToLifecycle(activity, CameraSelector.DEFAULT_BACK_CAMERA,
                new UseCaseGroup.Builder().setViewPort(viewport).addUseCase(preview).addUseCase(capture).build());
            view.getPreviewStreamState().observe(activity,
                state -> ready.accept(state == PreviewView.StreamState.STREAMING));
        } catch (RuntimeException error) {
            failure.accept(error);
        }
    }

    void take(File photo, Runnable saved, Consumer<Exception> failure) {
        if (closed || capture == null) return;
        if (view.getDisplay() != null) capture.setTargetRotation(view.getDisplay().getRotation());
        capture.takePicture(new ImageCapture.OutputFileOptions.Builder(photo).build(), main,
            new ImageCapture.OnImageSavedCallback() {
                @Override public void onImageSaved(ImageCapture.OutputFileResults result) {
                    if (closed) photo.delete();
                    else saved.run();
                }

                @Override public void onError(ImageCaptureException error) {
                    photo.delete();
                    if (!closed) failure.accept(error);
                }
            });
    }

    @Override public void close() {
        closed = true;
        boundCamera = null;
        view.setOnTouchListener(null);
        view.getPreviewStreamState().removeObservers(activity);
        if (provider != null && capture != null) {
            provider.unbind(preview, capture);
        }
    }
}
