package br.com.tradutor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.Test;

public class TranslationTest {
    private static LocalTranslator openModel() throws Exception {
        Path models = Path.of(System.getProperty("modelRoot"), "assets", "translation");
        try (InputStream vocabulary = Files.newInputStream(models.resolve("vocabulary.tsv"))) {
            return LocalTranslator.fromFiles(vocabulary,
                models.resolve("encoder.onnx").toFile(),
                models.resolve("decoder.onnx").toFile());
        }
    }

    @Test
    public void translatesAllDirectionsPreservesDetailsAndHandlesRealM4a() throws Exception {
        try (LocalTranslator translator = openModel()) {
            String translated = translator.translate("Waar is spoor 4?\nUitgang", "nl", "pt");
            String[] lines = translated.split("\n");
            assertEquals(translated, 2, lines.length);
            assertTrue(translated, lines[0].contains("4"));
            assertTrue(translated, lines[1].toLowerCase(Locale.ROOT).contains("saída"));

            List<String[]> destinations = List.of(
                new String[]{"nl", "trein"}, new String[]{"en", "train"},
                new String[]{"fr", "train"}, new String[]{"de", "zug"});
            for (String[] destination : destinations) {
                String result = translator.translate("Onde está o trem?", "pt", destination[0]);
                assertTrue(result, result.toLowerCase(Locale.ROOT).contains(destination[1]));
            }
            List<String[]> sources = List.of(
                new String[]{"en", "Where is the train?"},
                new String[]{"fr", "Où est le train ?"},
                new String[]{"de", "Wo ist der Zug?"});
            for (String[] source : sources) {
                String result = translator.translate(source[1], source[0], "pt");
                assertTrue(result, result.toLowerCase(Locale.ROOT).contains("trem"));
            }

            String dutchCaps = translator.translate("SPOOR 4\nGEEN TOEGANG\nUITGANG\nUITGANG LINKS\nINGANG\nVERTREK\nAANKOMST\nNIET INSTAPPEN\nVERBODEN TOEGANG\nTOILETTEN", "nl", "pt");
            String[] dutchLines = dutchCaps.split("\n");
            assertEquals(dutchCaps, 10, dutchLines.length);
            assertEquals("Plataforma 4", dutchLines[0]);
            assertEquals("Acesso proibido", dutchLines[1]);
            assertEquals("Saída", dutchLines[2]);
            assertEquals("Saída à esquerda", dutchLines[3]);
            assertEquals("Entrada", dutchLines[4]);
            assertEquals("Partida", dutchLines[5]);
            assertEquals("Chegada", dutchLines[6]);
            assertEquals("Não embarque", dutchLines[7]);
            assertEquals("Acesso proibido", dutchLines[8]);
            assertEquals("Banheiros", dutchLines[9]);

            String dutchMixed = translator.translate("VERTREK / DEPARTURES\nSPOOR4 - Amsterdam Centraal", "nl", "pt");
            String[] mixedLines = dutchMixed.split("\n");
            assertEquals(dutchMixed, 2, mixedLines.length);
            assertEquals("Partidas", mixedLines[0]);
            assertTrue(dutchMixed, mixedLines[1].toLowerCase(Locale.ROOT).contains("plataforma 4"));

            String germanCaps = translator.translate("AUSGANG\nNicht betreten", "de", "pt");
            String[] germanLines = germanCaps.split("\n");
            assertEquals(germanCaps, 2, germanLines.length);
            assertTrue(germanCaps, germanLines[0].toLowerCase(Locale.ROOT).contains("saída"));
            assertTrue(germanCaps, germanLines[1].toLowerCase(Locale.ROOT).contains("não"));

            String englishCaps = translator.translate("NO EXIT\nKeep clear", "en", "pt");
            String[] englishLines = englishCaps.split("\n");
            assertEquals(englishCaps, 2, englishLines.length);
            assertTrue(englishCaps, englishLines[0].toLowerCase(Locale.ROOT).contains("saída"));

            boolean[] review = {false};
            String delay = translator.translateProgressive(
                "Vertraging 15 minuten. Nieuwe vertrektijd 18:45 vanaf spoor 11b.",
                "nl", "pt", true, () -> false, null, flag -> review[0] = flag);
            String delayLower = delay.toLowerCase(Locale.ROOT);
            assertTrue(delay, delay.contains("15"));
            assertTrue(delay, delay.contains("18:45") || delay.contains("18h45"));
            assertTrue(delay, delayLower.contains("plataforma 11b"));
            assertTrue(delay, delayLower.contains("novo") || delayLower.contains("nova"));
            assertFalse("Expected clean verification: " + delay, review[0]);

            String room = translator.translate(
                "Ik zat op de bank. Die stond in de woonkamer naast de televisie.", "nl", "pt");
            assertTrue(room, room.toLowerCase(Locale.ROOT).contains("sofá"));

            String ways = translator.translate(
                "Na Holanda a gente vai de avião, de trem e de ônibus. Esses meios de transporte são importantes no dia a dia porque a mobilidade é importante para a nossa vida.",
                "pt", "nl");
            assertTrue(ways, ways.contains("vliegtuig") && ways.contains("trein") && ways.contains("bus"));

            String m4a = translator.translate(
                "Olá, tudo bem? Meu nome é Henrique, eu faço parte do projeto de teste dessa aplicativa para ter certeza de que nós conseguiríamos fazer o embarque correto na plataforma 547. No mais eu queria verificar como é que eu posso saber em relação ao símbolo de Valentina. Muito obrigado.",
                "pt", "nl");
            String m4aLower = m4a.toLowerCase(Locale.ROOT);
            assertTrue(m4a, m4a.contains("547"));
            assertTrue("Should translate boarding accurately: " + m4a, m4aLower.contains("instap"));
            assertFalse("Should not invent negation 'niet': " + m4a, m4aLower.contains(" niet "));
            assertTrue("Should preserve trailing courtesy: " + m4a,
                m4aLower.contains("bedankt") || m4aLower.contains("dank"));
        }
    }

    @Test
    public void splitsUnicodeWhitespaceAndStreamsProgressiveTranslation() throws Exception {
        assertEquals(List.of("Spoor", "4", "Uitgang"),
            TranslationTokenizer.splitWhitespace("  Spoor\u00A04\u202FUitgang\t"));
        assertEquals(List.of("O projeto começa em breve aqui na Holanda.", "", "Saída"),
            LocalTranslator.contextLines("O projeto começa em breve\naqui na Holanda.\n\nSaída"));
        assertEquals(2, LocalTranslator.splitSentences(
            "Vertraging 15 minuten. Nieuwe vertrektijd 18:45.").size());
        assertEquals(List.of("Plataforma 4", "Saída à esquerda.", "Não embarque"),
            LocalTranslator.speechChunks("Plataforma 4\nSaída à esquerda.\n\nNão embarque"));
        assertEquals("Plataforma 4. Saída à esquerda. Não embarque",
            LocalTranslator.joinLinesForSpeech("Plataforma 4\nSaída à esquerda.\n\nNão embarque"));

        try (LocalTranslator translator = openModel()) {
            List<String> partials = new ArrayList<>();
            String result = translator.translateProgressive(
                "SPOOR 4\nGEEN TOEGANG", "nl", "pt", () -> false, partials::add);
            assertTrue("Expected progressive partial updates", partials.size() >= 2);
            assertTrue(result, result.contains("4"));
            assertTrue(result, result.toLowerCase(Locale.ROOT).contains("acesso"));

            String cancelled = translator.translateProgressive(
                "Waar is de uitgang?", "nl", "pt", () -> true, partials::add);
            assertEquals("", cancelled);
        }
    }
}
