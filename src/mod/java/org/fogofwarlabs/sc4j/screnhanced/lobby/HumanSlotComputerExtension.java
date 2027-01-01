package org.fogofwarlabs.sc4j.screnhanced.lobby;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrSimulationExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.screnhanced.net.OwnProtocolExtension;

/**
 * Lets computers take the player slots a Use Map Settings map leaves to humans. The host of a LAN or Beacon.Link room sets such a slot to a
 * computer as in a melee room ({@link LanLobby#setComputersInHumanSlotsAllowed}), and the single-player create screen offers a computer for
 * each of the map's other human slots. A computer there takes the slot's map race, or the chosen race, Random by default, where the player
 * chooses the race, and acts only through the map's triggers. Every player of an SC:R Enhanced room runs SC:R Enhanced
 * ({@link OwnProtocolExtension#JOIN_VERSION}), so all of them follow the same slot rule.
 */
public final class HumanSlotComputerExtension implements ScrSimulationExtension {
    /**
     * Creates a {@link HumanSlotComputerExtension} instance.
     */
    public HumanSlotComputerExtension() {
    }

    /**
     * Returns whether a computer may take the player slots a Use Map Settings map leaves to humans: the single-player create screen offers
     * computers for the other slots of humans, and the host of a network lobby may give a computer such a slot. A computer there takes the slot's
     * map race, or the chosen race where the player chooses the race. The answer is the same each time. If no extension allows them, those slots
     * stay as in the SC:R mod.
     *
     * @return {@code true}, as computers are allowed in those slots
     */
    @Override
    public boolean allowsComputersInHumanSlots() {
        return true;
    }
}
