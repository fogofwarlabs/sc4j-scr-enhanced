/**
 * The network play of SC:R Enhanced: the games of a Beacon.Link network run on the SC4J engine's lobby and network protocol in delay or
 * rollback mode and await a silent player by the engine's standard waiting times ({@link OwnProtocolExtension}); a live game from a map pauses
 * by its own rule, with a cooldown instead of a count; and its waiting-for-players dialog shows the connection state of an awaited player and,
 * through the mod's overlay of the dialog file ({@code rez/timeout.ui.json}), offers to leave the game at any time. The texts follow the
 * client's text language, Korean or English ({@link NetworkText}).
 */
package org.fogofwarlabs.sc4j.screnhanced.net;
