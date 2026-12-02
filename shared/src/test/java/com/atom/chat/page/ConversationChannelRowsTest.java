package com.atom.chat.page;

import com.atom.chat.api.ui.ConversationUi;
import com.atom.chat.api.ui.NavigationUi;
import com.atom.chat.api.ui.UiContributions;
import com.atom.chat.channel.ChannelInbox;
import com.atom.chat.ui.SettingsGroupGlyphs;
import com.atom.chat.channel.ChannelWire;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationChannelRowsTest {
    @Test void anAvailableChannelReplacesThePlayerEmptyNotice() {
        var publicRow = new ConversationListPage.Row(ConversationListPage.RowKind.PUBLIC, null, null, 0, true, false, null);
        var channel = new ChannelInbox.Row(new ChannelWire.Entry(new ChannelWire.Key("lobby", "team"), "Team"), 1);
        var channelRow = new ConversationListPage.Row(ConversationListPage.RowKind.CHANNEL, null, null, 1, true, false, channel);
        assertTrue(ConversationListPage.showEmptyPlayerNotice(List.of(publicRow)));
        assertFalse(ConversationListPage.showEmptyPlayerNotice(List.of(publicRow, channelRow)));
    }

    @Test void registeredChannelIsOrderedAndDisappearsWhenTheSessionIsRevoked() {
        String route = "atomchat_test:channel_access";
        String group = "atomchat_test:custom_group";
        String member = "atomchat_test:channel";
        var available = new AtomicBoolean(true);
        NavigationUi.registerPage(route, new NavigationUi.Page("channel",
                () -> (canvas, viewport, context) -> {}, available::get));
        var roots = ConversationUi.items();
        var members = ConversationUi.members(group);
        roots.add(group, new ConversationUi.Group("group", SettingsGroupGlyphs.MESSAGE_LIST, false),
                UiContributions.Position.first());
        members.add(member, new ConversationUi.Channel("channel", null, route), UiContributions.Position.last());
        try {
            var list = new ConversationListPage(null);
            var initial = list.rows();
            assertEquals(List.of(group, member, ConversationUi.PUBLIC),
                    initial.stream().map(ConversationListPage.Row::id).toList());
            assertEquals(group, initial.get(1).groupId());
            available.set(false);
            NavigationUi.invalidatePage(route);
            assertEquals(List.of(group, ConversationUi.PUBLIC),
                    list.rows().stream().map(ConversationListPage.Row::id).toList());
            available.set(true);
            members.unregister(member);
            assertEquals(List.of(group, ConversationUi.PUBLIC),
                    list.rows().stream().map(ConversationListPage.Row::id).toList(),
                    "an unregistered channel must leave the usable rows immediately");
        } finally {
            roots.unregister(group);
            members.unregister(member);
        }
    }
}
