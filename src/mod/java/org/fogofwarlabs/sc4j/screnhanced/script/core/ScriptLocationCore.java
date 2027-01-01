package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.engine.script.ScriptNamespace;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.ToIntFunction;

/**
 * Defines {@code core.location}: the map locations by their index in the location records, from {@code 0} to {@code getCount()} minus one.
 * <p>
 * {@code getCount()}, {@code getName(id)} (the map string of the location, {@code null} without one), {@code findByName(name)} (the first
 * location with the name, {@code -1} for none), {@code getLeft}, {@code getTop}, {@code getRight}, {@code getBottom}, {@code getCenterX},
 * {@code getCenterY}, {@code setBounds(id, left, top, right, bottom)} and {@code setCenter(id, x, y)}. The bounds are map pixels;
 * {@code setBounds} sets the four bound DWORDs of the location as given, without masking or clamping, as an EUD write of the location
 * table does; {@code setCenter} moves the location as Move Location moves its destination, kept inside the map. {@code getFlags(id)} and
 * {@code setFlags(id, flags)} read and store the elevation flag WORD of the location as an EUD write does: a set bit leaves the units at its
 * elevation out of the location's unit searches (bits {@code 0} to {@code 2} the low, middle and high ground, bits {@code 3} to {@code 5} the
 * air above them).
 */
final class ScriptLocationCore {
    /**
     * The largest elevation flag WORD.
     */
    private static final int MAXIMUM_FLAGS = 0xFFFF;

    private final @NotNull ScriptGame scriptGame;

    /**
     * Creates a {@link ScriptLocationCore} instance.
     *
     * @param scriptGame the game binding
     */
    ScriptLocationCore(@NotNull ScriptGame scriptGame) {
        this.scriptGame = scriptGame;
    }

    /**
     * Defines the functions of {@code core.location}.
     *
     * @param namespace the namespace
     */
    void define(@NotNull ScriptNamespace namespace) {
        namespace.defineFunction("getCount", 0, call -> (double) ScrTriggerContext.LOCATION_COUNT);
        namespace.defineFunction("getName", 1, call -> ScriptCoreUtils.toNullable(this.findName(ScriptCoreUtils.readLocationId(call, 0))));
        namespace.defineFunction("findByName", 1, call -> {
            String name = call.getString(0);

            for (int id = 0; id < ScrTriggerContext.LOCATION_COUNT; id++) {
                if (name.equals(this.findName(id))) {
                    return (double) id;
                }
            }

            return (double) ScriptCoreUtils.NO_ID;
        });

        this.defineRead(namespace, "getLeft", TriggerLocation::getLeft);
        this.defineRead(namespace, "getTop", TriggerLocation::getTop);
        this.defineRead(namespace, "getRight", TriggerLocation::getRight);
        this.defineRead(namespace, "getBottom", TriggerLocation::getBottom);
        this.defineRead(namespace, "getCenterX", TriggerLocation::getCenterX);
        this.defineRead(namespace, "getCenterY", TriggerLocation::getCenterY);
        this.defineRead(namespace, "getFlags", TriggerLocation::getElevationFlags);
        namespace.defineFunction("setFlags", 2, call -> {
            this.scriptGame.checkWritable();

            int id = ScriptCoreUtils.readLocationId(call, 0);
            int flags = call.getInt(1);

            if (flags < 0 || flags > MAXIMUM_FLAGS) {
                throw ScriptRefusalException.newRangeError("The location flags {0} are not from 0 to {1}.", flags, MAXIMUM_FLAGS);
            }

            this.scriptGame.requireTriggerContext().getLocation(id).setElevationFlags(flags);

            return null;
        });

        namespace.defineFunction("setBounds", 5, call -> {
            this.scriptGame.checkWritable();

            int id = ScriptCoreUtils.readLocationId(call, 0);
            int left = call.getInt(1);
            int top = call.getInt(2);
            int right = call.getInt(3);
            int bottom = call.getInt(4);

            this.scriptGame.requireTriggerContext().getLocation(id).setBounds(left, top, right, bottom);

            return null;
        });
        namespace.defineFunction("setCenter", 3, call -> {
            this.scriptGame.checkWritable();

            int id = ScriptCoreUtils.readLocationId(call, 0);
            int centerX = call.getInt(1);
            int centerY = call.getInt(2);
            TriggerLocation location = this.scriptGame.requireTriggerContext().getLocation(id);

            this.scriptGame.getGame().getTriggerLocations().moveLocation(location, centerX, centerY);

            return null;
        });
    }

    /**
     * Defines a read of a location that returns an integer.
     */
    private void defineRead(@NotNull ScriptNamespace namespace, @NotNull String name, @NotNull ToIntFunction<TriggerLocation> read) {
        namespace.defineFunction(name, 1, call -> {
            int id = ScriptCoreUtils.readLocationId(call, 0);

            return (double) read.applyAsInt(this.scriptGame.requireTriggerContext().getLocation(id));
        });
    }

    /**
     * Finds the name of a location: the map string of its string index.
     *
     * @param id the location id
     * @return the name, or {@code null} if the location has no string or the map strings are unreadable
     */
    private @Nullable String findName(int id) {
        int stringIndex = this.scriptGame.requireTriggerContext().getLocation(id).getStringIndex();

        if (stringIndex == 0) {
            return null;
        }

        String name = this.scriptGame.getGame().getLocalClient().getMessageLines().getMapString(stringIndex);

        return name == null || name.isEmpty() ? null : name;
    }
}
