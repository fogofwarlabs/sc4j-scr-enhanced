package org.fogofwarlabs.sc4j.screnhanced.net;

import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogFormat;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrNetworkRequester;
import org.fogofwarlabs.sc4j.screnhanced.ScrEnhancedTestResources;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Checks that {@link WaitExtension} keeps the network's waiting rule, shows the connection states, and adds a Leave button without a hotkey to
 * a taller waiting-for-players dialog that only that button leaves the game from.
 */
final class WaitExtensionTest {
    private static final @NotNull Locale ENGLISH = Locale.of("en", "US");
    private static final @NotNull Locale KOREAN = Locale.of("ko", "KR");
    private static final @NotNull String PLAYER_NAME = "Player B";

    private static final int DROP_CONTROL = 2;
    private static final int OTHER_CONTROL = 4;

    private static final @NotNull String OVERLAY_FILE = "rez/timeout.ui.json";
    private static final @NotNull String DIALOG_NAME = "TimeOut";
    private static final @NotNull String DROP_TEXT = "Drop Players";
    private static final int INSTALLED_X = 184;
    private static final int INSTALLED_Y = 32;
    private static final int INSTALLED_WIDTH = 264;
    private static final int INSTALLED_HEIGHT = 286;
    private static final int INSTALLED_DROP_X = 20;
    private static final int INSTALLED_DROP_Y = 246;
    private static final int INSTALLED_DROP_WIDTH = 224;
    private static final int INSTALLED_DROP_HEIGHT = 28;

    private static final @NotNull String OTHER_TEXT_KEY = "screnhanced.other";
    /**
     * The code that marks the hotkey letter of a text.
     */
    private static final char HOTKEY_MARK = 0x04;

    /**
     * A requester that counts its actions.
     */
    private static final class CountingRequester implements ScrNetworkRequester {
        private int leaves;
        private int drops;

        private CountingRequester() {
            this.leaves = 0;
            this.drops  = 0;
        }

        @Override
        public void leaveGame() {
            this.leaves++;
        }

        @Override
        public void dropWaitingPlayers() {
            this.drops++;
        }
    }


    @Test
    void find_wait_policy_should_keep_the_waiting_rule_of_the_network() {
        Assertions.assertNull(new WaitExtension.Plugin().findWaitPolicy());
    }

    @Test
    void on_wait_dialog_press_should_leave_the_game_for_the_leave_button_only() {
        WaitExtension.Plugin plugin = new WaitExtension.Plugin();
        CountingRequester requester = new CountingRequester();

        Assertions.assertFalse(plugin.onWaitDialogPress(DROP_CONTROL, requester));
        Assertions.assertFalse(plugin.onWaitDialogPress(OTHER_CONTROL, requester));
        Assertions.assertEquals(0, requester.leaves);

        Assertions.assertTrue(plugin.onWaitDialogPress(WaitExtension.LEAVE_CONTROL, requester));
        Assertions.assertEquals(1, requester.leaves);
        Assertions.assertEquals(0, requester.drops);
    }

    @Test
    void find_waiting_player_text_should_show_the_connection_state() {
        WaitExtension.Plugin plugin = new WaitExtension.Plugin();

        Assertions.assertEquals("Player B (Reconnecting)", plugin.findWaitingPlayerText(PLAYER_NAME, ConnectionState.CONNECTING, ENGLISH));
        Assertions.assertEquals("Player B (No connection)", plugin.findWaitingPlayerText(PLAYER_NAME, ConnectionState.DISCONNECTED, ENGLISH));
        Assertions.assertNull(plugin.findWaitingPlayerText(PLAYER_NAME, ConnectionState.CONNECTED, ENGLISH), "the native line is the name");
    }

    @Test
    void dialog_overlay_adds_the_leave_button_in_a_taller_dialog() throws IOException {
        ControlDefinition drop = ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.PUSHBUTTON), DROP_CONTROL,
                                                                     INSTALLED_DROP_X, INSTALLED_DROP_Y, INSTALLED_DROP_WIDTH, INSTALLED_DROP_HEIGHT,
                                                                     Set.of(), DROP_TEXT, List.of());
        DialogDefinition installed = new DialogDefinition(DIALOG_NAME, INSTALLED_X, INSTALLED_Y, INSTALLED_WIDTH, INSTALLED_HEIGHT, List.of(drop));
        byte[] contents = Files.readAllBytes(ScrEnhancedTestResources.getModResources().resolve(OVERLAY_FILE));
        DialogDefinition merged = ScrDialogFormat.overlay(installed, contents, OVERLAY_FILE, ScrControlKinds.createRegistry());
        ControlDefinition leave = ScrDialogControlUtils.findControl(merged, WaitExtension.LEAVE_CONTROL);

        Assertions.assertNotNull(leave);
        Assertions.assertEquals(ScrControlType.PUSHBUTTON, ScrDialogControlUtils.getType(leave));
        Assertions.assertEquals(NetworkTextExtension.LEAVE_GAME_KEY, ScrDialogControlUtils.getModTextKey(leave), "the mod's own text");
        Assertions.assertEquals(List.of(drop, leave), merged.getControls(), "the installed controls stay and the button follows them");
        Assertions.assertTrue(merged.getHeight() > INSTALLED_HEIGHT, "the dialog grows");
        Assertions.assertTrue(leave.getY() + leave.getHeight() <= merged.getHeight(), "the dialog holds the button");
    }

    @Test
    void find_text_should_give_the_leave_button_text_without_a_hotkey() {
        NetworkTextExtension extension = new NetworkTextExtension();
        String english = extension.findText(NetworkTextExtension.LEAVE_GAME_KEY, ENGLISH);
        String korean = extension.findText(NetworkTextExtension.LEAVE_GAME_KEY, KOREAN);

        Assertions.assertEquals("Leave Game", english);
        Assertions.assertNotNull(korean);
        Assertions.assertNotEquals(english, korean, "a Korean client gets the Korean text");
        Assertions.assertEquals(-1, english.indexOf(HOTKEY_MARK));
        Assertions.assertEquals(-1, korean.indexOf(HOTKEY_MARK));
        Assertions.assertNull(extension.findText(OTHER_TEXT_KEY, ENGLISH), "the extension has no text for other keys");
    }
}
