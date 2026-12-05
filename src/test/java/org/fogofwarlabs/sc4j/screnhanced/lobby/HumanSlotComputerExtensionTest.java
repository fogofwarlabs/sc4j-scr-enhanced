package org.fogofwarlabs.sc4j.screnhanced.lobby;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtensionUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that SC:R Enhanced declares computers in the human slots of Use Map Settings games to the SC:R mod, whose single-player create screen
 * and LAN and Beacon.Link lobbies then offer them.
 */
final class HumanSlotComputerExtensionTest {
    @Test
    void the_scr_mod_offers_computers_in_human_slots() {
        Assertions.assertTrue(ScrClientExtensionUtils.allowsComputersInHumanSlots());
        Assertions.assertTrue(ScrNetworkExtensionUtils.allowsComputersInHumanSlots());
    }
}
