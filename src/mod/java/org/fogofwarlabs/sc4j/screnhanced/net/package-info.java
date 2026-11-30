/**
 * The network play of SC:R Enhanced: in a Beacon.Link room the lobby map arrives through the engine's transfer of payloads instead of the
 * chunks of message {@code 0x4f}; a live game from a map pauses by its own rule, with a cooldown instead of a count; and its waiting-for-players
 * dialog holds the countdown while a connection reopens and, through the mod's overlay of the dialog file ({@code rez/timeout.ui.json}), offers
 * to leave the game at any time. The texts follow the client's text language, Korean or English ({@link NetworkText}).
 */
package org.fogofwarlabs.sc4j.screnhanced.net;
