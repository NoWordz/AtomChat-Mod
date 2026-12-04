package com.atom.chat.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountFormPanelLayoutTest {
    @Test void labelRowsAndControlsKeepTheirGapsAtNormalAndCompactSizes() {
        float titleHeight = 23F;
        float bodyHeight = 20F;
        for (float height : new float[]{600F, 180F}) {
            var form = AccountFormPanel.layout(330F, height, titleHeight, bodyHeight);
            float textHeight = bodyHeight * form.scale();
            float lineGap = LayoutTokens.AUTH_FORM_LINE_GAP * form.scale();
            float sectionGap = LayoutTokens.AUTH_FORM_SECTION_GAP * form.scale();
            float padding = LayoutTokens.AUTH_FORM_PADDING * form.scale();

            assertEquals(padding, form.titleY() - titleHeight * form.scale() / 2F - form.box().y(), .01F);
            assertEquals(lineGap, form.username().y() - form.usernameLabelY() - textHeight / 2F, .01F);
            assertEquals(lineGap, form.password().y() - form.passwordLabelY() - textHeight / 2F, .01F);
            assertEquals(sectionGap, form.passwordLabelY() - textHeight / 2F - form.username().bottom(), .01F);
            assertEquals(lineGap, form.statusY() - textHeight / 2F - form.password().bottom(), .01F);
            assertEquals(padding, form.box().bottom() - form.submit().bottom(), .01F);
            assertTrue(form.box().y() > 0F && form.box().bottom() < height);
        }
    }
}
