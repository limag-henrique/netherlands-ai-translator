package br.com.tradutor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

public final class TravelView extends ScrollView {
    public interface Actions {
        void directionChanged(String foreignCode, boolean fromPortuguese);
        void voice();
        void photo();
        void gallery();
        void enhancePhoto();
        void translateText(String text);
        void speakSource(String text);
        void speakTarget();
        void stopSpeaking();
        void copyTranslation();
        void openSettings();
        void clearAll();
        void closePhoto();
        void textEdited(String text);
        void darkModeChanged(boolean darkMode);
    }

    private enum Language {
        DUTCH("nl", "Holandês", "Nederlands", new String[]{"Waar is de uitgang?", "Welk spoor?", "Geen toegang"}),
        ENGLISH("en", "Inglês", "English", new String[]{"Where is the exit?", "Which platform?", "No entry"}),
        FRENCH("fr", "Francês", "Français", new String[]{"Où est la sortie ?", "Quel quai ?", "Accès interdit"}),
        GERMAN("de", "Alemão", "Deutsch", new String[]{"Wo ist der Ausgang?", "Welches Gleis?", "Kein Zutritt"});

        final String code;
        final String label;
        final String nativeLabel;
        final String[] samples;

        Language(String code, String label, String nativeLabel, String[] samples) {
            this.code = code;
            this.label = label;
            this.nativeLabel = nativeLabel;
            this.samples = samples;
        }
    }

    private static final String[] PT_SAMPLES = {
        "Onde fica a estação?",
        "Quanto custa o bilhete?",
        "Não falo holandês"
    };

    private static final class Palette {
        final int paper;
        final int surface;
        final int surfaceAlt;
        final int hero;
        final int heroArc;
        final int cobalt;
        final int cobaltSoft;
        final int cobaltText;
        final int marigold;
        final int marigoldInk;
        final int coral;
        final int coralSoft;
        final int mint;
        final int mintSoft;
        final int mintText;
        final int danger;
        final int dangerSoft;
        final int dangerText;
        final int ink;
        final int muted;
        final int border;
        final int disabledBg;

        Palette(boolean dark) {
            if (dark) {
                paper = 0xff0e1526;
                surface = 0xff18233c;
                surfaceAlt = 0xff202f4f;
                hero = 0xff15348a;
                heroArc = 0xff1e45b0;
                cobalt = 0xff4c7dff;
                cobaltSoft = 0xff1f315f;
                cobaltText = 0xffa8c2ff;
                marigold = 0xffffd04d;
                marigoldInk = 0xff13203a;
                coral = 0xffff7058;
                coralSoft = 0xff3b2324;
                mint = 0xff2ec48f;
                mintSoft = 0xff12312a;
                mintText = 0xff7ae8bf;
                danger = 0xffe5484d;
                dangerSoft = 0xff361d24;
                dangerText = 0xffffa1a8;
                ink = 0xfff3f6fc;
                muted = 0xffa3b4d1;
                border = 0xff2a3b60;
                disabledBg = 0xff202d48;
            } else {
                paper = 0xfffff9f0;
                surface = 0xffffffff;
                surfaceAlt = 0xfff4efe6;
                hero = 0xff1b4fd8;
                heroArc = 0xff2b62f0;
                cobalt = 0xff1b4fd8;
                cobaltSoft = 0xffeaf0ff;
                cobaltText = 0xff1743b8;
                marigold = 0xffffc42e;
                marigoldInk = 0xff13203a;
                coral = 0xffe8543e;
                coralSoft = 0xfffdece9;
                mint = 0xff0e9f6e;
                mintSoft = 0xffe5f7f0;
                mintText = 0xff0a7551;
                danger = 0xffd93829;
                dangerSoft = 0xfffdecea;
                dangerText = 0xffa32116;
                ink = 0xff13203a;
                muted = 0xff52627e;
                border = 0xffe6dfd3;
                disabledBg = 0xffeae4d9;
            }
        }
    }

    private final Activity activity;
    private final Actions actions;
    private final LinearLayout page;
    private final FrameLayout heroBand;
    private LinearLayout cameraPanel;
    private Button shutter;
    private final HeroBackground heroBackground;
    private final TextView heroTitle;
    private final ImageButton themeButton;
    private final LinearLayout directionCard;
    private final LinearLayout fromPill;
    private final ImageView fromFlag;
    private final TextView fromLangText;
    private final ImageView fromChevron;
    private final ImageButton swapButton;
    private final LinearLayout toPill;
    private final ImageView toFlag;
    private final TextView toLangText;
    private final ImageView toChevron;
    private final LinearLayout voiceTile;
    private final FrameLayout voiceIconCircle;
    private final ImageView voiceIcon;
    private final TextView voiceTitle;
    private final TextView voiceTimer;
    private final View voiceMeterTrack;
    private final LinearLayout voiceMeterWrap;
    private final View voiceMeterFill;
    private final LinearLayout photoTile;
    private final FrameLayout photoIconCircle;
    private final ImageView photoIcon;
    private final TextView photoTitle;
    private final LinearLayout galleryChip;
    private final ImageView galleryIcon;
    private final TextView galleryLabel;
    private final LinearLayout statusBanner;
    private final ProgressBar statusSpinner;
    private final TextView statusText;
    private final TextView errorDetail;
    private final Button settingsButton;
    private final LinearLayout photoCard;
    private final TextView photoHeaderText;
    private final TextView photoCountPill;
    private final PhotoSelectionView photoSelection;
    private final Button photoExpandBtn;
    private final Button photoClearBtn;
    private final Button photoEnhanceBtn;
    private final Button photoCloseBtn;
    private final Button photoTranslateBtn;
    private FrameLayout fullscreenHost;
    private Consumer<Boolean> fullscreenStateChanged;
    private FrameLayout photoOverlay;
    private PhotoSelectionView fullscreenSelection;
    private TextView fullscreenCount;
    private Button fullscreenTranslateBtn;
    private Button fullscreenClearBtn;
    private Button fullscreenEnhanceBtn;
    private final LinearLayout sourceCard;
    private final ImageView sourceFlag;
    private final TextView sourceLabel;
    private final EditText sourceInput;
    private final Button translateBtn;
    private final Button speakSourceBtn;
    private final ImageButton clearBtn;
    private final LinearLayout translationCard;
    private final ImageView targetFlag;
    private final TextView translationLabel;
    private final TextView reviewBadge;
    private final TextView translatedText;
    private final Button speakTargetBtn;
    private final Button copyBtn;

    private Language foreign = Language.DUTCH;
    private boolean fromPortuguese;
    private boolean darkMode;
    private boolean enhancedPhoto;
    private boolean updatingInput;
    private boolean lastBusy;
    private boolean lastRecording;
    private String lastSpeakingRole;
    private boolean lastError;
    private boolean swapFlipped;
    private Palette p;
    private int topInset;
    private int bottomInset;

    public TravelView(Activity activity, Actions actions, boolean initialDarkMode) {
        super(activity);
        this.activity = activity;
        this.actions = actions;
        this.darkMode = initialDarkMode;
        this.p = new Palette(initialDarkMode);

        setFillViewport(true);
        setClipToPadding(false);
        setVerticalScrollBarEnabled(false);

        LinearLayout root = column();
        root.setClipChildren(false);
        root.setClipToPadding(false);
        addView(root, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 1. Clean cobalt header band
        heroBand = new FrameLayout(activity);
        heroBand.setElevation(0f);
        heroBackground = new HeroBackground();
        heroBand.setBackground(heroBackground);
        heroBand.setPadding(dp(16), dp(8), dp(16), dp(8));
        root.addView(heroBand, matchWidth());

        LinearLayout heroRow = row();
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroBand.addView(heroRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        heroTitle = label("Tradutor offline", 23, Color.WHITE, true);
        heroTitle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        heroTitle.setLetterSpacing(-0.03f);
        heading(heroTitle);
        heroRow.addView(heroTitle, weightedWidth());

        themeButton = new ImageButton(activity);
        themeButton.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        themeButton.setPadding(dp(10), dp(10), dp(10), dp(10));
        themeButton.setOnClickListener(view -> {
            darkMode = !darkMode;
            p = new Palette(darkMode);
            applyTheme();
            applySystemBars();
            actions.darkModeChanged(darkMode);
        });
        UiIcons.attachPressScale(themeButton);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        tbLp.setMarginStart(dp(10));
        heroRow.addView(themeButton, tbLp);

        // Main content column overlapping hero bottom
        page = column();
        page.setClipChildren(false);
        page.setClipToPadding(false);
        page.setPadding(dp(16), 0, dp(16), dp(28));
        page.setElevation(dp(4));
        root.addView(page, matchWidth());

        // 2. Floating direction capsule (always interactive, even during speech/translation)
        directionCard = row();
        directionCard.setGravity(Gravity.CENTER_VERTICAL);
        directionCard.setPadding(dp(8), dp(8), dp(8), dp(8));
        directionCard.setElevation(dp(8));
        LinearLayout.LayoutParams dirLp = matchWidth();
        dirLp.topMargin = dp(10);
        page.addView(directionCard, dirLp);

        fromPill = row();
        fromPill.setGravity(Gravity.CENTER_VERTICAL);
        fromPill.setMinimumHeight(dp(48));
        fromPill.setPadding(dp(10), dp(10), dp(8), dp(10));
        fromFlag = new ImageView(activity);
        fromPill.addView(fromFlag, new LinearLayout.LayoutParams(dp(20), dp(20)));
        fromLangText = label("", 15, Color.BLACK, true);
        LinearLayout.LayoutParams fltLp = weightedWidth();
        fltLp.setMarginStart(dp(8));
        fromPill.addView(fromLangText, fltLp);
        fromChevron = new ImageView(activity);
        fromPill.addView(fromChevron, new LinearLayout.LayoutParams(dp(18), dp(18)));
        fromPill.setOnClickListener(v -> chooseLanguage(false));
        UiIcons.attachPressScale(fromPill);
        directionCard.addView(fromPill, weightedWidth());

        swapButton = new ImageButton(activity);
        swapButton.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        swapButton.setContentDescription("Inverter direção");
        swapButton.setElevation(dp(3));
        swapButton.setOnClickListener(v -> {
            fromPortuguese = !fromPortuguese;
            swapFlipped = !swapFlipped;
            swapButton.animate().cancel();
            swapButton.animate().rotation(swapFlipped ? 180f : 0f).setDuration(260)
                .setInterpolator(new OvershootInterpolator(1.2f)).start();
            updateDirectionLabels();
            actions.directionChanged(foreign.code, fromPortuguese);
        });
        UiIcons.attachPressScale(swapButton);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        swLp.setMargins(dp(6), 0, dp(6), 0);
        directionCard.addView(swapButton, swLp);

        toPill = row();
        toPill.setGravity(Gravity.CENTER_VERTICAL);
        toPill.setMinimumHeight(dp(48));
        toPill.setPadding(dp(10), dp(10), dp(8), dp(10));
        toFlag = new ImageView(activity);
        toPill.addView(toFlag, new LinearLayout.LayoutParams(dp(20), dp(20)));
        toLangText = label("", 15, Color.BLACK, true);
        LinearLayout.LayoutParams tltLp = weightedWidth();
        tltLp.setMarginStart(dp(8));
        toPill.addView(toLangText, tltLp);
        toChevron = new ImageView(activity);
        toPill.addView(toChevron, new LinearLayout.LayoutParams(dp(18), dp(18)));
        toPill.setOnClickListener(v -> chooseLanguage(true));
        UiIcons.attachPressScale(toPill);
        directionCard.addView(toPill, weightedWidth());

        // 3. Compact, bold color-coded Bento buttons (zero extra subtitles)
        LinearLayout captureRow = row();
        add(page, captureRow, 14);

        voiceTile = column();
        voiceTile.setMinimumHeight(dp(80));
        voiceTile.setPadding(dp(16), dp(18), dp(16), dp(18));
        voiceTile.setElevation(dp(4));
        voiceTile.setClickable(true);
        voiceTile.setFocusable(true);
        voiceTile.setOnClickListener(v -> actions.voice());
        UiIcons.attachPressScale(voiceTile);
        LinearLayout vTop = row();
        vTop.setGravity(Gravity.CENTER_VERTICAL);
        voiceIconCircle = new FrameLayout(activity);
        voiceIcon = new ImageView(activity);
        voiceIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        voiceIconCircle.addView(voiceIcon, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        vTop.addView(voiceIconCircle, new LinearLayout.LayoutParams(dp(42), dp(42)));
        voiceTitle = label("Falar", 20, Color.WHITE, true);
        voiceTitle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        LinearLayout.LayoutParams vtLp = weightedWidth();
        vtLp.setMarginStart(dp(12));
        vTop.addView(voiceTitle, vtLp);
        voiceTimer = label("", 13, 0xf2ffffff, true);
        voiceTimer.setVisibility(GONE);
        vTop.addView(voiceTimer);
        voiceTile.addView(vTop, matchWidth());

        voiceMeterWrap = row();
        voiceMeterWrap.setVisibility(GONE);
        voiceMeterWrap.setGravity(Gravity.CENTER_VERTICAL);
        voiceMeterTrack = new View(activity);
        FrameLayout meterBox = new FrameLayout(activity);
        meterBox.addView(voiceMeterTrack, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(6), Gravity.CENTER_VERTICAL));
        voiceMeterFill = new View(activity);
        meterBox.addView(voiceMeterFill, new FrameLayout.LayoutParams(
            dp(16), dp(6), Gravity.START | Gravity.CENTER_VERTICAL));
        voiceMeterWrap.addView(meterBox, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
        add(voiceTile, voiceMeterWrap, 10);
        captureRow.addView(voiceTile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        photoTile = column();
        photoTile.setMinimumHeight(dp(80));
        photoTile.setPadding(dp(16), dp(18), dp(16), dp(18));
        photoTile.setElevation(dp(4));
        photoTile.setClickable(true);
        photoTile.setFocusable(true);
        photoTile.setOnClickListener(v -> actions.photo());
        UiIcons.attachPressScale(photoTile);
        LinearLayout pTop = row();
        pTop.setGravity(Gravity.CENTER_VERTICAL);
        photoIconCircle = new FrameLayout(activity);
        photoIcon = new ImageView(activity);
        photoIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        photoIconCircle.addView(photoIcon, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        pTop.addView(photoIconCircle, new LinearLayout.LayoutParams(dp(42), dp(42)));
        photoTitle = label("Foto", 20, Color.WHITE, true);
        photoTitle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        LinearLayout.LayoutParams ptiLp = weightedWidth();
        ptiLp.setMarginStart(dp(12));
        pTop.addView(photoTitle, ptiLp);
        photoTile.addView(pTop, matchWidth());
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        ptLp.setMarginStart(dp(10));
        captureRow.addView(photoTile, ptLp);

        // Concise utility row: Galeria only
        LinearLayout utilRow = row();
        utilRow.setGravity(Gravity.CENTER_VERTICAL);
        add(page, utilRow, 10);

        galleryChip = row();
        galleryChip.setGravity(Gravity.CENTER);
        galleryChip.setPadding(dp(16), 0, dp(16), 0);
        galleryChip.setClickable(true);
        galleryChip.setFocusable(true);
        galleryChip.setOnClickListener(v -> actions.gallery());
        UiIcons.attachPressScale(galleryChip);
        galleryIcon = new ImageView(activity);
        galleryChip.addView(galleryIcon, new LinearLayout.LayoutParams(dp(19), dp(19)));
        galleryLabel = label("Galeria", 14.5f, Color.BLACK, true);
        LinearLayout.LayoutParams glLp = wrap();
        glLp.setMarginStart(dp(8));
        galleryChip.addView(galleryLabel, glLp);
        utilRow.addView(galleryChip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        // 4. Floating bottom status / error banner (attached to rootFrame so page cards never shift)
        statusBanner = column();
        statusBanner.setPadding(dp(14), dp(10), dp(14), dp(10));
        statusBanner.setElevation(dp(12));
        statusBanner.setClickable(false);
        statusBanner.setVisibility(GONE);
        LinearLayout statusHead = row();
        statusHead.setGravity(Gravity.CENTER_VERTICAL);
        statusSpinner = new ProgressBar(activity, null, android.R.attr.progressBarStyleSmall);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        spLp.setMarginEnd(dp(10));
        statusHead.addView(statusSpinner, spLp);
        statusText = label("", 13.5f, Color.BLACK, true);
        statusText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusHead.addView(statusText, weightedWidth());
        statusBanner.addView(statusHead, matchWidth());

        errorDetail = label("", 11.5f, Color.GRAY, false);
        errorDetail.setTextIsSelectable(true);
        errorDetail.setVisibility(GONE);
        add(statusBanner, errorDetail, 4);

        settingsButton = pillButton("Abrir configurações", 13, 38);
        settingsButton.setVisibility(GONE);
        settingsButton.setOnClickListener(v -> actions.openSettings());
        add(statusBanner, settingsButton, 8);

        // 5. Photo selection card (Google Lens style)
        photoCard = column();
        photoCard.setPadding(dp(12), dp(12), dp(12), dp(12));
        photoCard.setElevation(dp(3));
        photoCard.setVisibility(GONE);
        add(page, photoCard, 12);

        LinearLayout photoHead = row();
        photoHead.setGravity(Gravity.CENTER_VERTICAL);
        photoHeaderText = label("Foto", 13.5f, Color.BLACK, true);
        heading(photoHeaderText);
        photoHead.addView(photoHeaderText, weightedWidth());
        photoCountPill = label("", 12, Color.BLACK, true);
        photoCountPill.setPadding(dp(10), dp(4), dp(10), dp(4));
        photoHead.addView(photoCountPill);
        photoCard.addView(photoHead, matchWidth());

        photoSelection = new PhotoSelectionView(activity);
        add(photoCard, photoSelection, 8);

        LinearLayout photoToolsRow1 = row();
        add(photoCard, photoToolsRow1, 10);
        photoExpandBtn = pillButton("Expandir", 13.5f, 46);
        photoExpandBtn.setOnClickListener(v -> openPhotoFullscreen());
        UiIcons.attachPressScale(photoExpandBtn);
        photoToolsRow1.addView(photoExpandBtn, weightedWidth());

        photoClearBtn = pillButton("Limpar", 13.5f, 46);
        photoClearBtn.setOnClickListener(v -> photoSelection.clearSelection());
        LinearLayout.LayoutParams pclrLp = weightedWidth();
        pclrLp.setMarginStart(dp(8));
        photoToolsRow1.addView(photoClearBtn, pclrLp);

        LinearLayout photoToolsRow2 = row();
        add(photoCard, photoToolsRow2, 8);
        photoEnhanceBtn = pillButton("Realçar", 13.5f, 46);
        photoEnhanceBtn.setOnClickListener(v -> actions.enhancePhoto());
        photoToolsRow2.addView(photoEnhanceBtn, weightedWidth());

        photoCloseBtn = pillButton("Fechar", 13.5f, 46);
        photoCloseBtn.setOnClickListener(v -> actions.closePhoto());
        LinearLayout.LayoutParams pcoLp = weightedWidth();
        pcoLp.setMarginStart(dp(8));
        photoToolsRow2.addView(photoCloseBtn, pcoLp);

        photoTranslateBtn = pillButton("Traduzir", 15.5f, 50);
        photoTranslateBtn.setOnClickListener(v -> actions.translateText(photoSelection.selectedText()));
        UiIcons.attachPressScale(photoTranslateBtn);
        add(photoCard, photoTranslateBtn, 10);

        photoSelection.setListener((selectedText, selectedCount, totalCount) -> {
            syncPhotoSelectionUi(selectedText, selectedCount, totalCount);
        });

        // 6. Editable source card (always editable, even while translating)
        sourceCard = column();
        sourceCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        sourceCard.setElevation(dp(2));
        add(page, sourceCard, 12);

        LinearLayout srcHeader = row();
        srcHeader.setGravity(Gravity.CENTER_VERTICAL);
        sourceFlag = new ImageView(activity);
        srcHeader.addView(sourceFlag, new LinearLayout.LayoutParams(dp(16), dp(16)));
        sourceLabel = label("", 13, Color.BLACK, true);
        LinearLayout.LayoutParams srcLblLp = weightedWidth();
        srcLblLp.setMarginStart(dp(7));
        srcHeader.addView(sourceLabel, srcLblLp);
        sourceCard.addView(srcHeader, matchWidth());

        sourceInput = new EditText(activity);
        sourceInput.setTextSize(17.5f);
        sourceInput.setMinLines(3);
        sourceInput.setMaxLines(Integer.MAX_VALUE);
        sourceInput.setHorizontallyScrolling(false);
        sourceInput.setVerticalScrollBarEnabled(false);
        sourceInput.setScrollContainer(false);
        sourceInput.setNestedScrollingEnabled(false);
        sourceInput.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sourceInput.setGravity(Gravity.TOP | Gravity.START);
        sourceInput.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        sourceInput.setHint("Digite aqui…");
        sourceInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        sourceInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (updatingInput) return;
                String value = s == null ? "" : s.toString();
                actions.textEdited(value);
                updateActionStates();
            }
        });
        add(sourceCard, sourceInput, 10);

        LinearLayout srcActions = row();
        srcActions.setGravity(Gravity.CENTER_VERTICAL);
        add(sourceCard, srcActions, 12);

        translateBtn = pillButton("Traduzir", 15, 48);
        translateBtn.setOnClickListener(v -> actions.translateText(getSourceText()));
        UiIcons.attachPressScale(translateBtn);
        srcActions.addView(translateBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.45f));

        speakSourceBtn = pillButton("Ouvir", 14.5f, 48);
        speakSourceBtn.setOnClickListener(v -> {
            if ("source".equals(lastSpeakingRole)) {
                actions.stopSpeaking();
            } else {
                actions.speakSource(getSourceText());
            }
        });
        UiIcons.attachPressScale(speakSourceBtn);
        LinearLayout.LayoutParams ssbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.05f);
        ssbLp.setMarginStart(dp(8));
        srcActions.addView(speakSourceBtn, ssbLp);

        clearBtn = new ImageButton(activity);
        clearBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        clearBtn.setContentDescription("Limpar");
        clearBtn.setOnClickListener(v -> actions.clearAll());
        UiIcons.attachPressScale(clearBtn);
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        clrLp.setMarginStart(dp(8));
        srcActions.addView(clearBtn, clrLp);

        // 7. Translation card (clean, zero timing labels)
        translationCard = column();
        translationCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        translationCard.setElevation(dp(3));
        translationCard.setVisibility(GONE);
        add(page, translationCard, 14);

        LinearLayout tgtHead = row();
        tgtHead.setGravity(Gravity.CENTER_VERTICAL);
        targetFlag = new ImageView(activity);
        tgtHead.addView(targetFlag, new LinearLayout.LayoutParams(dp(16), dp(16)));
        translationLabel = label("", 13, Color.BLACK, true);
        LinearLayout.LayoutParams tlLp = weightedWidth();
        tlLp.setMarginStart(dp(7));
        tgtHead.addView(translationLabel, tlLp);
        reviewBadge = label("Confira o sentido", 11.5f, 0xff7a4d00, true);
        reviewBadge.setPadding(dp(9), dp(3), dp(9), dp(3));
        reviewBadge.setVisibility(GONE);
        tgtHead.addView(reviewBadge);
        translationCard.addView(tgtHead, matchWidth());

        translatedText = label("", 24, Color.BLACK, true);
        translatedText.setTextIsSelectable(true);
        translatedText.setLineSpacing(dp(3), 1.12f);
        add(translationCard, translatedText, 10);

        LinearLayout tgtActions = row();
        tgtActions.setGravity(Gravity.CENTER_VERTICAL);
        add(translationCard, tgtActions, 14);

        speakTargetBtn = pillButton("Ouvir", 15, 48);
        speakTargetBtn.setOnClickListener(v -> {
            if ("target".equals(lastSpeakingRole)) {
                actions.stopSpeaking();
            } else {
                actions.speakTarget();
            }
        });
        UiIcons.attachPressScale(speakTargetBtn);
        tgtActions.addView(speakTargetBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f));

        copyBtn = pillButton("Copiar", 14, 48);
        copyBtn.setOnClickListener(v -> {
            actions.copyTranslation();
            copyBtn.setText("Copiado");
            copyBtn.postDelayed(() -> {
                if (isAttachedToWindow()) copyBtn.setText("Copiar");
            }, 1400);
        });
        UiIcons.attachPressScale(copyBtn);
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cpLp.setMarginStart(dp(8));
        tgtActions.addView(copyBtn, cpLp);

        updateDirectionLabels();
        applyTheme();
        render(false, false, null, "", "", false, false, "", "", false);
        setOnApplyWindowInsetsListener((view, insets) -> {
            Insets sys = insets.getInsets(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            topInset = sys.top;
            bottomInset = sys.bottom;
            heroBand.setPadding(dp(16), topInset + dp(8), dp(16), dp(8));
            page.setPadding(dp(16), 0, dp(16), Math.max(sys.bottom, dp(12)) + dp(24));
            if (statusBanner.getLayoutParams() instanceof FrameLayout.LayoutParams bannerLp) {
                bannerLp.bottomMargin = Math.max(bottomInset, dp(12)) + dp(12);
                statusBanner.setLayoutParams(bannerLp);
            }
            return insets;
        });
    }

    public void render(boolean busy, boolean recording, String speakingRole,
                       String message, String detail, boolean isError, boolean needsPermissionSettings,
                       String source, String result, boolean needsReview) {
        lastBusy = busy;
        lastRecording = recording;
        lastSpeakingRole = speakingRole;
        lastError = isError;

        if (!source.equals(getSourceText()) && !sourceInput.hasFocus()) {
            setSourceText(source);
        }

        boolean hasMessage = message != null && !message.trim().isEmpty();
        boolean hasDetail = detail != null && !detail.trim().isEmpty();
        statusBanner.setVisibility(hasMessage || hasDetail ? VISIBLE : GONE);
        statusSpinner.setVisibility(busy && !isError && !recording ? VISIBLE : GONE);
        show(statusText, message);
        show(errorDetail, detail);
        settingsButton.setVisibility(needsPermissionSettings ? VISIBLE : GONE);
        styleStatusBanner();

        boolean hasResult = show(translatedText, result);
        translationCard.setVisibility(hasResult ? VISIBLE : GONE);
        reviewBadge.setVisibility(hasResult && needsReview ? VISIBLE : GONE);

        updateActionStates();
    }

    void forceSourceText(String source) {
        if (!source.equals(getSourceText())) {
            setSourceText(source);
        }
        updateActionStates();
    }

    void updateAudioLevel(float level, int elapsedSeconds) {
        if (!lastRecording) return;
        int min = elapsedSeconds / 60;
        int sec = elapsedSeconds % 60;
        voiceTimer.setText(String.format(Locale.ROOT, "%d:%02d", min, sec));
        int trackWidth = voiceMeterTrack.getWidth();
        if (trackWidth > 0) {
            int fillW = Math.max(dp(10), Math.round(trackWidth * Math.max(0.08f, Math.min(1f, level))));
            ViewGroup.LayoutParams lp = voiceMeterFill.getLayoutParams();
            lp.width = fillW;
            voiceMeterFill.setLayoutParams(lp);
        }
    }

    void showPhoto(Bitmap bitmap, List<PhotoSelectionView.Segment> segments, boolean isEnhanced) {
        enhancedPhoto = isEnhanced;
        photoEnhanceBtn.setText(isEnhanced ? "Desfazer" : "Realçar");
        stylePill(photoEnhanceBtn, enhancedPhoto ? p.coral : p.coralSoft,
            enhancedPhoto ? Color.WHITE : p.coral, p.disabledBg, p.muted, 12);
        if (fullscreenEnhanceBtn != null) {
            fullscreenEnhanceBtn.setText(isEnhanced ? "Desfazer" : "Realçar");
            stylePill(fullscreenEnhanceBtn, enhancedPhoto ? p.coral : 0x33ffffff,
                Color.WHITE, 0x22ffffff, 0x88ffffff, 12);
        }
        photoSelection.setPhoto(bitmap, segments);
        if (fullscreenSelection != null && photoOverlay != null) {
            fullscreenSelection.bindSharedState(photoSelection.getBitmap(), photoSelection.getSegments());
            fullscreenSelection.post(fullscreenSelection::invalidate);
        }
        photoCard.setVisibility(VISIBLE);
        photoCountPill.setText(photoSelection.selectedCount() + "/" + photoSelection.totalCount());
        if (fullscreenCount != null) {
            fullscreenCount.setText(photoSelection.selectedCount() + "/" + photoSelection.totalCount());
        }
        if (photoOverlay == null) {
            post(() -> {
                if (photoCard.getVisibility() == VISIBLE) {
                    smoothScrollTo(0, Math.max(0, photoCard.getTop() - dp(12)));
                }
            });
        }
        updateActionStates();
    }

    void setFullscreenHost(FrameLayout host, Consumer<Boolean> onOpenChanged) {
        this.fullscreenHost = host;
        this.fullscreenStateChanged = onOpenChanged;
        if (host != null && statusBanner.getParent() != host) {
            if (statusBanner.getParent() instanceof ViewGroup oldParent) {
                oldParent.removeView(statusBanner);
            }
            FrameLayout.LayoutParams bannerLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
            bannerLp.setMargins(dp(16), 0, dp(16), Math.max(bottomInset, dp(12)) + dp(12));
            host.addView(statusBanner, bannerLp);
        }
    }

    private void syncPhotoSelectionUi(String selectedText, int selectedCount, int totalCount) {
        photoCountPill.setText(selectedCount + "/" + totalCount);
        String trLabel = selectedCount > 0 ? "Traduzir (" + selectedCount + ")" : "Traduzir";
        photoTranslateBtn.setText(trLabel);
        if (fullscreenCount != null) fullscreenCount.setText(selectedCount + "/" + totalCount);
        if (fullscreenTranslateBtn != null) {
            fullscreenTranslateBtn.setText(trLabel);
            fullscreenTranslateBtn.setEnabled(selectedCount > 0);
        }
        if (fullscreenClearBtn != null) fullscreenClearBtn.setEnabled(selectedCount > 0);
        photoSelection.invalidate();
        if (fullscreenSelection != null) fullscreenSelection.invalidate();
        setSourceText(selectedText);
        actions.textEdited(selectedText);
        updateActionStates();
    }

    private void openPhotoFullscreen() {
        Bitmap bmp = photoSelection.getBitmap();
        if (bmp == null || bmp.isRecycled()) return;
        if (photoOverlay != null) return;
        ViewGroup host = fullscreenHost != null ? fullscreenHost : activity.findViewById(android.R.id.content);
        if (host == null) return;

        photoOverlay = new FrameLayout(activity);
        photoOverlay.setBackgroundColor(0xff0b1220);
        photoOverlay.setClickable(true);
        photoOverlay.setFocusable(true);
        photoOverlay.setElevation(dp(24));

        LinearLayout sheet = column();
        sheet.setBackgroundColor(0xff0b1220);

        LinearLayout topBar = row();
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(16), Math.max(dp(14), topInset + dp(10)), dp(16), dp(10));
        fullscreenCount = label(photoSelection.selectedCount() + "/" + photoSelection.totalCount(), 14, 0xff13203a, true);
        fullscreenCount.setPadding(dp(12), dp(6), dp(12), dp(6));
        fullscreenCount.setBackground(shape(0xffffc42e, 99));
        topBar.addView(fullscreenCount);
        View spacer = new View(activity);
        topBar.addView(spacer, new LinearLayout.LayoutParams(0, dp(1), 1f));
        Button closeFs = pillButton("Fechar", 14, 46);
        stylePill(closeFs, 0x2effffff, Color.WHITE, 0x22ffffff, 0x88ffffff, 14);
        closeFs.setOnClickListener(v -> closePhotoFullscreen());
        topBar.addView(closeFs);
        sheet.addView(topBar, matchWidth());

        fullscreenSelection = new PhotoSelectionView(activity);
        fullscreenSelection.setFullScreen(true);
        fullscreenSelection.setDarkMode(true);
        fullscreenSelection.setWillNotDraw(false);
        fullscreenSelection.bindSharedState(bmp, photoSelection.getSegments());
        fullscreenSelection.setListener(this::syncPhotoSelectionUi);
        sheet.addView(fullscreenSelection, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottomBar = column();
        bottomBar.setPadding(dp(14), dp(10), dp(14), Math.max(dp(18), bottomInset + dp(12)));
        bottomBar.setBackgroundColor(0xe60e1526);
        LinearLayout fsTools = row();
        fullscreenClearBtn = pillButton("Limpar", 13.5f, 46);
        stylePill(fullscreenClearBtn, 0x24ffffff, Color.WHITE, 0x1effffff, 0x77ffffff, 12);
        fullscreenClearBtn.setOnClickListener(v -> fullscreenSelection.clearSelection());
        fsTools.addView(fullscreenClearBtn, weightedWidth());

        fullscreenEnhanceBtn = pillButton(enhancedPhoto ? "Desfazer" : "Realçar", 13.5f, 46);
        stylePill(fullscreenEnhanceBtn, enhancedPhoto ? p.coral : 0x24ffffff, Color.WHITE, 0x1effffff, 0x77ffffff, 12);
        fullscreenEnhanceBtn.setOnClickListener(v -> actions.enhancePhoto());
        LinearLayout.LayoutParams feLp = weightedWidth();
        feLp.setMarginStart(dp(8));
        fsTools.addView(fullscreenEnhanceBtn, feLp);
        bottomBar.addView(fsTools, matchWidth());

        int sel = photoSelection.selectedCount();
        fullscreenClearBtn.setEnabled(sel > 0);
        fullscreenTranslateBtn = pillButton(sel > 0 ? "Traduzir (" + sel + ")" : "Traduzir", 15.5f, 50);
        stylePill(fullscreenTranslateBtn, 0xffffc42e, 0xff13203a, 0x33ffffff, 0x88ffffff, 14);
        fullscreenTranslateBtn.setEnabled(sel > 0);
        fullscreenTranslateBtn.setOnClickListener(v -> {
            String chosen = photoSelection.selectedText();
            closePhotoFullscreen();
            actions.translateText(chosen);
        });
        add(bottomBar, fullscreenTranslateBtn, 10);
        sheet.addView(bottomBar, matchWidth());

        photoOverlay.addView(sheet, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        host.addView(photoOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        photoOverlay.bringToFront();
        fullscreenSelection.post(fullscreenSelection::invalidate);
        if (fullscreenStateChanged != null) fullscreenStateChanged.accept(true);
    }

    void closePhotoFullscreen() {
        if (photoOverlay == null) return;
        ViewGroup parent = (ViewGroup) photoOverlay.getParent();
        if (parent != null) parent.removeView(photoOverlay);
        photoOverlay = null;
        fullscreenSelection = null;
        fullscreenCount = null;
        fullscreenTranslateBtn = null;
        fullscreenClearBtn = null;
        fullscreenEnhanceBtn = null;
        if (fullscreenStateChanged != null) fullscreenStateChanged.accept(false);
    }

    void showCamera(View preview, Runnable capture, Runnable close) {
        cameraPanel = column();
        cameraPanel.setPadding(dp(10), dp(10), dp(10), dp(10));
        styleRounded(cameraPanel, p.surface, 22, 1, p.border, false);
        LinearLayout.LayoutParams size = matchWidth();
        size.topMargin = dp(12);
        page.addView(cameraPanel, 1, size);

        FrameLayout viewport = new FrameLayout(activity);
        viewport.setBackground(shape(Color.BLACK, 16));
        viewport.setClipToOutline(true);
        viewport.addView(preview, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int screenH = getResources().getDisplayMetrics().heightPixels;
        int cameraHeight = Math.max(dp(460), Math.min(dp(620), Math.round(screenH * 0.58f)));
        cameraPanel.addView(viewport, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cameraHeight));

        LinearLayout controls = row();
        add(cameraPanel, controls, 8);

        shutter = pillButton("Capturar", 15f, 48);
        stylePill(shutter, p.coral, Color.WHITE, p.disabledBg, p.muted, 14);
        shutter.setEnabled(false);
        shutter.setOnClickListener(view -> capture.run());
        UiIcons.attachPressScale(shutter);
        controls.addView(shutter, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f));

        Button cancel = pillButton("Fechar", 14f, 48);
        stylePill(cancel, p.surfaceAlt, p.ink, p.disabledBg, p.muted, 14);
        LinearLayout.LayoutParams closeSize = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        closeSize.setMarginStart(dp(8));
        controls.addView(cancel, closeSize);
        cancel.setOnClickListener(view -> close.run());
        scrollTo(0, 0);
        updateActionStates();
    }

    void setCameraReady(boolean ready) {
        if (shutter != null) shutter.setEnabled(ready);
    }

    void hideCamera() {
        if (cameraPanel != null) page.removeView(cameraPanel);
        cameraPanel = null;
        shutter = null;
        updateActionStates();
    }

    void hidePhoto() {
        closePhotoFullscreen();
        enhancedPhoto = false;
        photoSelection.clearPhoto();
        photoCard.setVisibility(GONE);
    }

    void restoreDirection(String foreignCode, boolean portugueseSource) {
        for (Language lang : Language.values()) {
            if (lang.code.equals(foreignCode)) foreign = lang;
        }
        fromPortuguese = portugueseSource;
        updateDirectionLabels();
    }

    void applySystemBars() {
        if (activity.getWindow() == null || activity.getWindow().peekDecorView() == null) return;
        activity.getWindow().setStatusBarColor(p.hero);
        activity.getWindow().setNavigationBarColor(p.paper);
        WindowInsetsController controller = activity.getWindow().getInsetsController();
        if (controller != null) {
            int navMask = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            int statusMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
            controller.setSystemBarsAppearance(0, statusMask);
            controller.setSystemBarsAppearance(darkMode ? 0 : navMask, navMask);
        }
    }

    String getSourceText() {
        Editable text = sourceInput.getText();
        return text == null ? "" : text.toString();
    }

    private void setSourceText(String value) {
        updatingInput = true;
        sourceInput.setText(value);
        sourceInput.setSelection(value.length());
        updatingInput = false;
    }

    private void updateActionStates() {
        boolean hasSource = !getSourceText().trim().isEmpty();
        boolean hasTarget = translatedText.getVisibility() == VISIBLE
            && !translatedText.getText().toString().trim().isEmpty();

        // Language switching, direction swap, and source editing stay ALWAYS unlocked
        fromPill.setEnabled(true);
        toPill.setEnabled(true);
        swapButton.setEnabled(true);
        sourceInput.setEnabled(cameraPanel == null);

        photoTile.setEnabled(!lastBusy && !lastRecording);
        photoTile.setAlpha(!lastRecording ? 1f : 0.6f);
        galleryChip.setEnabled(!lastBusy && !lastRecording);
        galleryChip.setAlpha(!lastRecording ? 1f : 0.55f);

        voiceTile.setEnabled(!lastBusy || lastRecording);
        voiceTile.setAlpha(1f);
        voiceTitle.setText(lastRecording ? "Parar" : "Falar");
        voiceTimer.setVisibility(lastRecording ? VISIBLE : GONE);
        if (!lastRecording) voiceTimer.setText("");
        voiceMeterWrap.setVisibility(lastRecording ? VISIBLE : GONE);
        voiceIcon.setImageDrawable(UiIcons.tinted(activity,
            lastRecording ? R.drawable.ic_stop : R.drawable.ic_mic, Color.WHITE, 22));
        styleRounded(voiceTile, lastRecording ? p.danger : p.cobalt, 22, 0, 0, true);

        translateBtn.setEnabled(hasSource);
        translateBtn.setCompoundDrawablesRelative(
            UiIcons.tinted(activity, R.drawable.ic_arrow_right,
                hasSource ? p.marigoldInk : p.muted, 18),
            null, null, null);
        translateBtn.setCompoundDrawablePadding(dp(6));

        boolean speakingSource = "source".equals(lastSpeakingRole);
        speakSourceBtn.setText(speakingSource ? "Parar" : "Ouvir");
        speakSourceBtn.setCompoundDrawablesRelative(
            UiIcons.tinted(activity, speakingSource ? R.drawable.ic_stop : R.drawable.ic_volume,
                speakingSource ? Color.WHITE : (hasSource ? p.cobaltText : p.muted), 18),
            null, null, null);
        speakSourceBtn.setCompoundDrawablePadding(dp(6));
        speakSourceBtn.setEnabled(speakingSource || hasSource);
        stylePill(speakSourceBtn,
            speakingSource ? p.danger : p.cobaltSoft,
            speakingSource ? Color.WHITE : p.cobaltText, p.disabledBg, p.muted, 14);

        boolean canClear = hasSource || hasTarget || photoCard.getVisibility() == VISIBLE;
        clearBtn.setEnabled(canClear);
        clearBtn.setImageDrawable(UiIcons.tinted(activity, R.drawable.ic_trash,
            canClear ? p.muted : (darkMode ? 0xff465878 : 0xffbfb7a8), 20));
        styleRounded(clearBtn, p.surfaceAlt, 14, 0, 0, true);

        boolean speakingTarget = "target".equals(lastSpeakingRole);
        speakTargetBtn.setText(speakingTarget ? "Parar" : "Ouvir");
        speakTargetBtn.setCompoundDrawablesRelative(
            UiIcons.tinted(activity, speakingTarget ? R.drawable.ic_stop : R.drawable.ic_volume, Color.WHITE, 19),
            null, null, null);
        speakTargetBtn.setCompoundDrawablePadding(dp(7));
        speakTargetBtn.setEnabled(speakingTarget || hasTarget);
        stylePill(speakTargetBtn,
            speakingTarget ? p.danger : p.mint,
            Color.WHITE, p.disabledBg, p.muted, 14);

        copyBtn.setEnabled(hasTarget);
        copyBtn.setCompoundDrawablesRelative(
            UiIcons.tinted(activity, R.drawable.ic_copy, darkMode ? p.mintText : p.ink, 16),
            null, null, null);
        copyBtn.setCompoundDrawablePadding(dp(5));

        int sel = photoSelection.selectedCount();
        int tot = photoSelection.totalCount();
        photoTranslateBtn.setEnabled(sel > 0);
        photoExpandBtn.setEnabled(tot > 0);
        photoClearBtn.setEnabled(sel > 0);
        photoEnhanceBtn.setEnabled(!lastRecording);
        photoCloseBtn.setEnabled(true);

    }

    private void chooseLanguage(boolean tappedRightPill) {
        // Allow changing the foreign language from either pill (if user taps PT side, flip to make it natural)
        boolean makeFromPt = tappedRightPill;
        if ((tappedRightPill && !fromPortuguese) || (!tappedRightPill && fromPortuguese)) {
            // Tapped the Portuguese side: open picker for the other language anyway, keeping user in control
            makeFromPt = fromPortuguese;
        }
        final boolean targetDirection = makeFromPt;
        Language[] options = Language.values();
        String[] labels = new String[options.length];
        for (int i = 0; i < options.length; i++) {
            labels[i] = options[i].label + "  (" + options[i].nativeLabel + ")";
        }
        int dialogTheme = darkMode
            ? android.R.style.Theme_DeviceDefault_Dialog_Alert
            : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        new AlertDialog.Builder(activity, dialogTheme)
            .setTitle("Idioma")
            .setSingleChoiceItems(labels, foreign.ordinal(), (dialog, position) -> {
                dialog.dismiss();
                if (foreign != options[position] || fromPortuguese != targetDirection) {
                    foreign = options[position];
                    fromPortuguese = targetDirection;
                    updateDirectionLabels();
                    actions.directionChanged(foreign.code, fromPortuguese);
                }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void updateDirectionLabels() {
        String srcCode = fromPortuguese ? "pt" : foreign.code;
        String tgtCode = fromPortuguese ? foreign.code : "pt";
        String srcName = fromPortuguese ? "Português" : foreign.label;
        String tgtName = fromPortuguese ? foreign.label : "Português";

        fromFlag.setImageDrawable(UiIcons.flagDot(srcCode, dp(20)));
        toFlag.setImageDrawable(UiIcons.flagDot(tgtCode, dp(20)));
        fromLangText.setText(srcName);
        toLangText.setText(tgtName);
        fromChevron.setVisibility(fromPortuguese ? GONE : VISIBLE);
        toChevron.setVisibility(fromPortuguese ? VISIBLE : GONE);
        fromPill.setContentDescription("Origem: " + srcName);
        toPill.setContentDescription("Destino: " + tgtName);

        sourceFlag.setImageDrawable(UiIcons.flagDot(srcCode, dp(16)));
        targetFlag.setImageDrawable(UiIcons.flagDot(tgtCode, dp(16)));
        sourceLabel.setText(srcName);
        translationLabel.setText(tgtName);
        sourceInput.setTextLocale(Locale.forLanguageTag("pt".equals(srcCode) ? "pt-BR" : srcCode));
        translatedText.setTextLocale(Locale.forLanguageTag("pt".equals(tgtCode) ? "pt-BR" : tgtCode));
    }

    private void applyTheme() {
        setBackgroundColor(p.paper);
        heroBackground.setColors(p.hero, p.heroArc);
        heroTitle.setTextColor(Color.WHITE);
        themeButton.setImageDrawable(UiIcons.tinted(activity,
            darkMode ? R.drawable.ic_sun : R.drawable.ic_moon,
            darkMode ? 0xffffd04d : Color.WHITE, 20));
        themeButton.setContentDescription(darkMode ? "Modo claro" : "Modo noturno");
        styleRounded(themeButton, 0x28ffffff, 99, 0, 0, true);

        styleRounded(directionCard, p.surface, 26, 1, p.border, false);
        fromLangText.setTextColor(p.ink);
        toLangText.setTextColor(p.ink);
        fromChevron.setImageDrawable(UiIcons.tinted(activity, R.drawable.ic_chevron_down, p.muted, 18));
        toChevron.setImageDrawable(UiIcons.tinted(activity, R.drawable.ic_chevron_down, p.muted, 18));
        styleRounded(fromPill, p.surfaceAlt, 20, 0, 0, true);
        styleRounded(toPill, p.surfaceAlt, 20, 0, 0, true);
        swapButton.setImageDrawable(UiIcons.tinted(activity, R.drawable.ic_swap, p.marigoldInk, 22));
        styleRounded(swapButton, p.marigold, 99, 0, 0, true);

        styleRounded(voiceIconCircle, 0x2effffff, 99, 0, 0, false);
        voiceMeterTrack.setBackground(shape(0x40ffffff, 99));
        voiceMeterFill.setBackground(shape(0xffffc42e, 99));

        photoIcon.setImageDrawable(UiIcons.tinted(activity, R.drawable.ic_camera, Color.WHITE, 22));
        styleRounded(photoIconCircle, 0x2effffff, 99, 0, 0, false);
        styleRounded(photoTile, p.coral, 22, 0, 0, true);

        galleryIcon.setImageDrawable(UiIcons.tinted(activity, R.drawable.ic_gallery, p.cobaltText, 19));
        galleryLabel.setTextColor(p.cobaltText);
        styleRounded(galleryChip, p.surface, 99, 1, p.border, true);

        styleRounded(photoCard, p.surface, 22, 1, p.border, false);
        photoHeaderText.setTextColor(p.ink);
        photoCountPill.setTextColor(p.marigoldInk);
        photoCountPill.setBackground(shape(p.marigold, 99));
        photoSelection.setDarkMode(darkMode);
        stylePill(photoExpandBtn, p.cobaltSoft, p.cobaltText, p.disabledBg, p.muted, 12);
        stylePill(photoClearBtn, p.surfaceAlt, p.ink, p.disabledBg, p.muted, 12);
        stylePill(photoEnhanceBtn, enhancedPhoto ? p.coral : p.coralSoft,
            enhancedPhoto ? Color.WHITE : p.coral, p.disabledBg, p.muted, 12);
        stylePill(photoCloseBtn, p.surfaceAlt, p.muted, p.disabledBg, p.muted, 12);
        stylePill(photoTranslateBtn, p.marigold, p.marigoldInk, p.disabledBg, p.muted, 14);

        styleRounded(sourceCard, p.surface, 22, 1, p.border, false);
        sourceLabel.setTextColor(p.ink);
        sourceInput.setTextColor(p.ink);
        sourceInput.setHintTextColor(p.muted);
        GradientDrawable inputBg = shape(p.paper, 14);
        inputBg.setStroke(dp(1), p.border);
        sourceInput.setBackground(inputBg);
        stylePill(translateBtn, p.marigold, p.marigoldInk, p.disabledBg, p.muted, 14);

        styleRounded(translationCard, p.mintSoft, 24, 1, darkMode ? 0xff1e4d41 : 0xffbfead9, false);
        translationLabel.setTextColor(p.mintText);
        reviewBadge.setTextColor(darkMode ? 0xffffd98a : 0xff7a4d00);
        reviewBadge.setBackground(shape(darkMode ? 0xff4c3612 : 0xffffecc0, 99));
        translatedText.setTextColor(p.ink);
        stylePill(copyBtn, p.surface, darkMode ? p.mintText : p.ink, p.disabledBg, p.muted, 14);

        stylePill(settingsButton, p.danger, Color.WHITE, p.disabledBg, p.muted, 12);
        styleStatusBanner();
        updateActionStates();
    }

    private void styleStatusBanner() {
        int bg = lastError ? p.dangerSoft : p.cobaltSoft;
        int stroke = lastError ? p.danger : (darkMode ? 0xff2b427c : 0xffc8d8ff);
        statusBanner.setBackground(strokeShape(bg, 18, 1, stroke));
        statusText.setTextColor(lastError ? p.dangerText : p.ink);
        errorDetail.setTextColor(p.muted);
        statusSpinner.setIndeterminateTintList(ColorStateList.valueOf(p.cobalt));
    }

    private void styleRounded(View view, int fill, int radiusDp, int strokeDp, int strokeColor, boolean ripple) {
        GradientDrawable base = strokeShape(fill, radiusDp, strokeDp, strokeColor);
        if (ripple) {
            int rippleColor = (fill == p.marigold || fill == p.surface || fill == p.surfaceAlt)
                ? 0x2213203a : 0x33ffffff;
            view.setBackground(new RippleDrawable(
                ColorStateList.valueOf(rippleColor), base, shape(Color.WHITE, radiusDp)));
        } else {
            view.setBackground(base);
        }
    }

    private void stylePill(Button btn, int fill, int fg, int disFill, int disFg, int radiusDp) {
        int[] disabled = {-android.R.attr.state_enabled};
        int[] normal = {};
        btn.setTextColor(new ColorStateList(new int[][]{disabled, normal}, new int[]{disFg, fg}));
        btn.setBackgroundTintList(null);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(disabled, shape(disFill, radiusDp));
        int ripple = fg == Color.WHITE ? 0x38ffffff : 0x2213203a;
        bg.addState(normal, new RippleDrawable(
            ColorStateList.valueOf(ripple), shape(fill, radiusDp), shape(Color.WHITE, radiusDp)));
        btn.setBackground(bg);
    }

    private GradientDrawable strokeShape(int fill, int radiusDp, int strokeDp, int strokeColor) {
        GradientDrawable d = shape(fill, radiusDp);
        if (strokeDp > 0) d.setStroke(dp(strokeDp), strokeColor);
        return d;
    }

    private GradientDrawable shape(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private static final class HeroBackground extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stripe = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wave = new Path();

        void setColors(int base, int accent) {
            bg.setColor(base);
            arc.setColor(accent);
            stripe.setColor(0x1fffffff);
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            int w = getBounds().width();
            int h = getBounds().height();
            canvas.drawRect(0, 0, w, h, bg);
            wave.reset();
            wave.moveTo(0, h * 0.65f);
            wave.cubicTo(w * 0.35f, h * 0.30f, w * 0.65f, h * 0.90f, w, h * 0.42f);
            wave.lineTo(w, h);
            wave.lineTo(0, h);
            wave.close();
            canvas.drawPath(wave, arc);
            canvas.drawCircle(w * 0.88f, h * 0.16f, h * 0.28f, stripe);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter cf) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }

    private static boolean show(TextView view, String text) {
        boolean present = text != null && !text.trim().isEmpty();
        view.setVisibility(present ? VISIBLE : GONE);
        if (present && !text.contentEquals(view.getText())) {
            view.setText(text);
        }
        return present;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(activity);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(activity);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private TextView label(String text, float size, int color, boolean medium) {
        TextView v = new TextView(activity);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (medium) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return v;
    }

    private Button pillButton(String text, float textSize, int minHeightDp) {
        Button b = new Button(activity);
        b.setText(text);
        b.setTextSize(textSize);
        b.setAllCaps(false);
        b.setMinHeight(dp(minHeightDp));
        b.setMinimumHeight(dp(minHeightDp));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setStateListAnimator(null);
        return b;
    }

    private static void heading(TextView view) {
        view.setAccessibilityHeading(true);
    }

    private static LinearLayout.LayoutParams weightedWidth() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void add(LinearLayout parent, View child, int marginTopDp) {
        LinearLayout.LayoutParams lp = matchWidth();
        lp.topMargin = dp(marginTopDp);
        parent.addView(child, lp);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
