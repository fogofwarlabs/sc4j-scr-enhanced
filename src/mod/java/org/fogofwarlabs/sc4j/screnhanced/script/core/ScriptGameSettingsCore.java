package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.scr.core.GameSettings;
import org.fogofwarlabs.sc4j.scr.data.format.replay.ReplayHeaderBuilder;
import org.fogofwarlabs.sc4j.scr.game.frame.GameFrame;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.game.state.ContextExpansion;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.util.function.ToIntFunction;

/**
 * Defines the functions of {@code core.game} over the game speed, the game settings and the cheat flags.
 * <p>
 * The speed: {@code getSpeed()} (the speed index from {@code 0} slowest to {@value GameSpeed#FASTEST} fastest), {@code getSpeedDuration(speed)}
 * and {@code setSpeedDuration(speed, milliseconds)} (the frame duration table that EUD writes change; the frame duration reads it at once, a
 * speed override of the game name wins over it, and the turn timeouts of a network game keep the durations of their last fill).
 * <p>
 * The settings the game started with, read-only: {@code isMultiplayer()} (the multiplayer session byte is not {@code 0}), {@code getGameType()}
 * and {@code getGameSubtype()} (the WORDs of the game header), {@code getVictoryCondition()}, {@code getResourceType()},
 * {@code getStartingMinerals()}, {@code getStartingUnits()} and {@code getTournamentMode()} (the game options), {@code areCheatsEnabled()}
 * (the game option that permits the cheat command). {@code getExpansion()} and {@code setExpansion(value)} read and store the expansion byte of
 * the game context ({@code 0} StarCraft), which the upgrade, technology, requirement, speed and computer routines test.
 * <p>
 * The cheat flags ({@link org.fogofwarlabs.sc4j.scr.game.state.GameCheats}): {@code getCheatFlags()}; {@code setCheatFlags(flags)} stores the
 * flags as an EUD write does, without the reveal update or the one-shot grants; {@code applyCheats(flags)} runs the cheat command routine, which
 * does nothing when the game options forbid cheats or, in a network game, when more than one human plays.
 */
final class ScriptGameSettingsCore {
    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptGameSettingsCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptGameSettingsCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the speed, settings and cheat functions of {@code core.game}.
     *
     * @param namespace the {@code core.game} namespace
     */
    void define(@NotNull ScriptNamespace namespace) {
        this.defineSpeedFunctions(namespace);
        this.defineSettingFunctions(namespace);
        this.defineCheatFunctions(namespace);
    }

    private void defineSpeedFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getSpeed", 0, call -> (double) this.requireSpeed().getSpeedIndex());
        namespace.defineFunction("getSpeedDuration", 1, call -> {
            GameSpeed speed = this.requireSpeed();
            int index = ScriptCoreUtils.requireId("speed", call.getInt(0), speed.getTableSize());

            return (double) Integer.toUnsignedLong(speed.getTableDuration(index));
        });
        namespace.defineFunction("setSpeedDuration", 2, call -> {
            this.scriptGame.checkWritable();

            GameSpeed speed = this.requireSpeed();
            int index = ScriptCoreUtils.requireId("speed", call.getInt(0), speed.getTableSize());
            int duration = ScriptCoreUtils.readUnsigned(call, 1, "frame duration");

            speed.setTableDuration(index, duration);

            return null;
        });
    }

    private void defineSettingFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("isMultiplayer", 0, call -> this.scriptGame.requireTriggerContext().getMultiplayerSession() != 0);
        namespace.defineFunction("getGameType", 0, call -> (double) this.readHeaderWord(ReplayHeaderBuilder.GAME_TYPE_OFFSET));
        namespace.defineFunction("getGameSubtype", 0, call -> (double) this.readHeaderWord(ReplayHeaderBuilder.GAME_SUBTYPE_OFFSET));
        this.defineSettingRead(namespace, "getVictoryCondition", GameSettings::getVictoryCondition);
        this.defineSettingRead(namespace, "getResourceType", GameSettings::getResourceType);
        namespace.defineFunction("getStartingMinerals", 0, call -> (double) this.requireSettings().getStartingMinerals());
        this.defineSettingRead(namespace, "getStartingUnits", GameSettings::getCreateInitialUnits);
        this.defineSettingRead(namespace, "getTournamentMode", GameSettings::getTournamentMode);
        namespace.defineFunction("areCheatsEnabled", 0, call -> this.scriptGame.getGame().areCheatsEnabled());

        namespace.defineFunction("getExpansion", 0, call -> (double) this.getExpansion().getValue());
        namespace.defineFunction("setExpansion", 1, call -> {
            this.scriptGame.checkWritable();

            int value = ScriptCoreUtils.requireId("expansion byte", call.getInt(0), ScriptCoreUtils.BYTE_MAXIMUM + 1);

            this.getExpansion().setValue(value);

            return null;
        });
    }

    /**
     * Defines a read of an integer game option.
     */
    private void defineSettingRead(@NotNull ScriptNamespace namespace, @NotNull String name, @NotNull ToIntFunction<GameSettings> read) {
        namespace.defineFunction(name, 0, call -> (double) read.applyAsInt(this.requireSettings()));
    }

    private void defineCheatFunctions(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getCheatFlags", 0, call -> {
            int flags = this.requireFrame().getVisibility().getCheatFlags();

            return (double) Integer.toUnsignedLong(flags);
        });
        namespace.defineFunction("setCheatFlags", 1, call -> {
            this.scriptGame.checkWritable();

            int flags = (int) ScriptCoreUtils.readLong(call, 0);

            this.requireFrame().getVisibility().setCheatFlags(flags);

            return null;
        });
        namespace.defineFunction("applyCheats", 1, call -> {
            this.scriptGame.checkWritable();

            int flags = (int) ScriptCoreUtils.readLong(call, 0);

            this.requireFrame();
            this.scriptGame.getGame().getGameCheats().apply(flags, this.scriptGame.getInstructionLimit());

            return null;
        });
    }

    /**
     * @return the frame timing of the game
     * @throws ScriptRefusalException if the game has no frame timing
     */
    private @NotNull GameSpeed requireSpeed() {
        GameSpeed speed = this.scriptGame.requireTriggerContext().getFrameTiming();

        if (speed == null) {
            throw ScriptRefusalException.newTypeError("The game has no frame timing.");
        }

        return speed;
    }

    /**
     * @return the game options the game started with
     * @throws ScriptRefusalException if the game has none
     */
    private @NotNull GameSettings requireSettings() {
        GameSettings settings = this.scriptGame.getGame().getGameSettings();

        if (settings == null) {
            throw ScriptRefusalException.newTypeError("The game has no game settings.");
        }

        return settings;
    }

    /**
     * @return the frame controls of the game, which hold the cheat flags
     * @throws ScriptRefusalException if the game has no frame
     */
    private @NotNull GameFrame requireFrame() {
        GameFrame frame = this.scriptGame.getGame().getFrame();

        if (frame == null) {
            throw ScriptRefusalException.newTypeError("The game has no frame controls.");
        }

        return frame;
    }

    private @NotNull ContextExpansion getExpansion() {
        return this.scriptGame.getGame().getPlayerTable().requirePlayerUpgrades().getExpansion();
    }

    /**
     * Reads an unsigned WORD of the game header.
     *
     * @throws ScriptRefusalException if the game has no game header
     */
    private int readHeaderWord(int offset) {
        Game game = this.scriptGame.getGame();
        byte[] header = game.getGameContext().getGameHeaderSection();

        if (header == null || offset + Short.BYTES > header.length) {
            throw ScriptRefusalException.newTypeError("The game has no game header.");
        }

        return LittleEndianUtils.readUnsigned16(header, offset);
    }
}
