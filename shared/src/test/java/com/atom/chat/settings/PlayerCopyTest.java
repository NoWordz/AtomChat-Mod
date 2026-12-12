package com.atom.chat.settings;

import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlayerCopyTest {
    @Test void shippedLanguageFilesOmitSentenceFinalPeriods() throws Exception {
        for (String locale : List.of("zh_cn", "en_us")) {
            try (var stream = getClass().getResourceAsStream("/assets/atomchat/lang/" + locale + ".json")) {
                assertNotNull(stream, locale);
                var language = JsonParser.parseReader(new java.io.InputStreamReader(stream,
                        java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                for (var entry : language.entrySet()) {
                    String text = entry.getValue().getAsString().stripTrailing();
                    if (text.endsWith("...") || text.matches("(?s).*(?:\\b[A-Za-z]\\.){2,}$")
                            || text.matches("(?s).*https?://\\S+$")) continue;
                    assertFalse(text.endsWith("。") || text.endsWith("."), locale + " " + entry.getKey());
                }
            }
        }
    }
}
