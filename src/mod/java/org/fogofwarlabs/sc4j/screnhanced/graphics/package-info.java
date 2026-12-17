/**
 * The graphics of SC:R Enhanced that maps change, drawn as presentation only.
 * <p>
 * EUD maps place GRPs and anims in game memory and name them through the image GRP table and the image array, write terrain pictures to the
 * tileset data in memory, and write the game screen bitmap and the console dialogs, the text box, their controls, dialog pictures and console
 * transparency. A map script replaces image graphics with the GRPs and anims of the map's resources, which win over the EUD pointers of the same
 * image, replaces terrain pictures, and sets console settings and pictures, which are merged with what EUD memory gives item by item.
 */
package org.fogofwarlabs.sc4j.screnhanced.graphics;
