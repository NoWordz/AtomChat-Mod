package com.atom.chat.notification;

import com.atom.chat.ui.UiLayout;
import com.atom.lib.design.atomchat.UiTokens;

/** The editor paints and hits the exact same handle and toolbar rectangles. */
public record NotificationHudEditorLayout(UiLayout.Rect toolbar, UiLayout.Rect reset,
                                          UiLayout.Rect cancel, UiLayout.Rect save, UiLayout.Rect handle,
                                          UiLayout.Rect bannerChoice, UiLayout.Rect chatChoice) {
    public UiLayout.Rect corner(UiLayout.Rect box, int index) {
        float x = (index & 1) == 0 ? box.x() : box.right();
        float y = (index & 2) == 0 ? box.y() : box.bottom();
        return new UiLayout.Rect(x - handle.w() / 2, y - handle.h() / 2, handle.w(), handle.h());
    }

    public static NotificationHudEditorLayout of(float width,float height,UiLayout.Rect banner) {
        return of(width, height, banner, false);
    }

    public static NotificationHudEditorLayout of(float width,float height,UiLayout.Rect component, boolean choices) {
        return of(width, height, component, null, choices);
    }

    public static NotificationHudEditorLayout of(float width,float height,UiLayout.Rect component,
                                                 UiLayout.Rect other, boolean choices) {
        float gap=UiTokens.PANEL_TOP_GAP, pad=UiTokens.PANEL_BOTTOM_PAD;
        float w=Math.max(1,Math.min(UiTokens.HUD_EDITOR_TOOLBAR_W,width-pad*2));
        float h=UiTokens.ACTION_BUTTON_SIZE*3 + (choices ? UiTokens.BUTTON_H + gap : 0F);
        float maxY = Math.max(pad, height - h - pad);
        float preferred = component.bottom() > height - h - pad * 2 ? pad : maxY;
        float x0 = (width - w) / 2F;
        float y = other == null ? preferred : clearToolbarY(x0, w, h, pad, maxY, preferred, component, other);
        var toolbar=new UiLayout.Rect(x0,y,w,h);
        float buttonW=(w-pad*2-gap*2)/3;
        float buttonY=y+h-pad-UiTokens.BUTTON_H;
        float x=toolbar.x()+pad;
        float handleSize=UiTokens.EDGE_CONTROL_INSET*3;
        float choiceWidth = Math.max(1F, (w - pad * 2F - gap) / 2F);
        float choiceY = buttonY - UiTokens.BUTTON_H - gap;
        return new NotificationHudEditorLayout(toolbar,
                new UiLayout.Rect(x,buttonY,buttonW,UiTokens.BUTTON_H),
                new UiLayout.Rect(x+buttonW+gap,buttonY,buttonW,UiTokens.BUTTON_H),
                new UiLayout.Rect(x+2*(buttonW+gap),buttonY,buttonW,UiTokens.BUTTON_H),
                new UiLayout.Rect(component.right()-handleSize/2,component.bottom()-handleSize/2,handleSize,handleSize),
                new UiLayout.Rect(x, choiceY, choiceWidth, choices ? UiTokens.BUTTON_H : 0F),
                new UiLayout.Rect(x + choiceWidth + gap, choiceY, choiceWidth, choices ? UiTokens.BUTTON_H : 0F));
    }

    private static float clearToolbarY(float x, float w, float h, float minY, float maxY, float preferred,
                                       UiLayout.Rect first, UiLayout.Rect second) {
        float gap = UiTokens.PANEL_TOP_GAP;
        float bestY = preferred;
        float bestOverlap = overlap(x, preferred, w, h, first) + overlap(x, preferred, w, h, second);
        for (float target : new float[]{minY, maxY, first.y() - h - gap, first.bottom() + gap,
                second.y() - h - gap, second.bottom() + gap}) {
            float y = Math.max(minY, Math.min(maxY, target));
            float score = overlap(x, y, w, h, first) + overlap(x, y, w, h, second);
            if (score < bestOverlap || score == bestOverlap && Math.abs(y - preferred) < Math.abs(bestY - preferred)) {
                bestY = y;
                bestOverlap = score;
            }
        }
        return bestY;
    }

    private static float overlap(float x, float y, float w, float h, UiLayout.Rect other) {
        return Math.max(0F, Math.min(x + w, other.right()) - Math.max(x, other.x()))
                * Math.max(0F, Math.min(y + h, other.bottom()) - Math.max(y, other.y()));
    }
}
