package org.fogofwarlabs.sc4j.screnhanced.lobby;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension;
import org.fogofwarlabs.sc4j.scr.net.extension.ScrNetworkExtension;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;

/**
 * Lets computers take the player slots a Use Map Settings map leaves to humans. The host of a LAN or Beacon.Link room sets such a slot to a
 * computer as in a melee room ({@link LanLobby#setComputersInHumanSlotsAllowed}), and the single-player create screen offers a computer for
 * each of the map's other human slots. A computer there takes the slot's map race, or the chosen race, Random by default, where the player
 * chooses the race, and acts only through the map's triggers. Every player of an SC:R Enhanced room runs SC:R Enhanced
 * ({@link LanLobby#JOIN_VERSION}), so all of them follow the same slot rule.
 */
public final class HumanSlotComputerExtension implements ScrClientExtension, ScrNetworkExtension {
    /**
     * Tells whether computers may take the player slots a Use Map Settings map leaves to humans: in LAN and Beacon.Link rooms, where the host
     * gives them those slots ({@link LanLobby#setComputersInHumanSlotsAllowed}), and on the single-player create screen, which offers them. The
     * extension answers the same every time.
     *
     * @return {@code true}, as computers are allowed in those slots
     */
    @Override
    public boolean allowsComputersInHumanSlots() {
        return true;
    }
}
