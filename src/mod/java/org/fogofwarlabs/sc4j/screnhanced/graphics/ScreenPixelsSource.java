package org.fogofwarlabs.sc4j.screnhanced.graphics;

import org.jetbrains.annotations.NotNull;

/**
 * A simulation plugin of a game that sets classic screen pixels ({@link ScreenPixels}); the classic screen of the game finds it among the game's
 * simulation plugins and shows its pixels over those of EUD memory ({@link ClassicScreenGraphics}).
 */
public interface ScreenPixelsSource {
    /**
     * @return the screen pixels of the plugin, the same instance for the whole game
     */
    @NotNull ScreenPixels getScreenPixels();
}
