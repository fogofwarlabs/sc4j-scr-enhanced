package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitSpawnedEvent;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.extension.simulation.SimulationUnit;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitHandle;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitPool;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * The generations of the unit slots that a script sees ({@code core.unit.getGeneration}): the number of units a slot has held, so two units of one
 * slot have different generations. The generation of the unit pool ({@link UnitPool#getGeneration}) has five bits and repeats after
 * {@value #NATIVE_GENERATION_COUNT} units of a slot.
 * <p>
 * The generations are a column of the unit pool ({@link #declareColumns}), counted for each spawned unit ({@link UnitSpawnedEvent}). The engine
 * writes the column to the state hash and to the game snapshot. A saved game holds it in the save form of the script ({@link #writeSaveForm}).
 */
final class ScriptUnitGenerations implements GameSystem {
    /**
     * The key of the system, whose instance holds the generations of its game.
     */
    static final @NotNull SystemKey<ScriptUnitGenerations> KEY = SystemKey.of("scr-enhanced.unit-generations", ScriptUnitGenerations.class);

    /**
     * The number of different generations of the unit pool.
     */
    private static final int NATIVE_GENERATION_COUNT = 32;

    private static final @NotNull ColumnKey<IntColumn> GENERATION = ColumnKey.ofInt("scr-enhanced.unit-generation", 0, ColumnReset.KEEP);

    /**
     * Adds the system of the generations to the games of a definition.
     *
     * @param definition the open definition builder
     */
    static void extendDefinition(GameDefinition.@NotNull Builder definition) {
        definition.useSystem(KEY, context -> new ScriptUnitGenerations());
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The unit generations are not attached.");
        }

        return value;
    }


    private @Nullable UnitSystem unitSystem;
    private @Nullable IntColumn generations;

    /**
     * Creates a {@link ScriptUnitGenerations} instance that is not attached.
     */
    private ScriptUnitGenerations() {
        this.unitSystem  = null;
        this.generations = null;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit column of the generations.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, GENERATION);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Resolves the unit system and the column of the generations, then listens to {@link UnitSpawnedEvent}.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        IntColumn generations = game.getPool(Unit.KIND).getColumn(GENERATION);

        this.unitSystem  = game.getSystem(UnitSystem.KEY);
        this.generations = generations;

        game.getEvents().addListener(UnitSpawnedEvent.TYPE, event -> {
            int index = event.getUnit().getIndex();

            generations.set(index, generations.get(index) + 1);
        });
    }


    /**
     * Returns the generation of a slot: that of the unit it holds, or of the last unit it held.
     *
     * @param id the slot index, from {@code 1} to the capacity of the unit pool
     * @return the generation, {@code 0} for a slot that has held no unit
     */
    int getGeneration(int id) {
        return requireAttached(this.generations).get(id);
    }

    /**
     * Returns the generation of a captured unit. It is counted back from the current generation of the slot by the units that the slot has held
     * since, fewer than {@value #NATIVE_GENERATION_COUNT}.
     *
     * @param unit the captured unit
     * @return the generation that the slot had when the unit was captured
     */
    int getGeneration(@NotNull SimulationUnit unit) {
        UnitPool pool = requireAttached(this.unitSystem).requireUnitPool();
        int id = unit.getUnit().getIndex();
        int laterUnits = pool.getGeneration(id) - UnitHandle.getGeneration(unit.getHandle(), pool.getCapacity());

        return Math.max(0, this.getGeneration(id) - Math.floorMod(laterUnits, NATIVE_GENERATION_COUNT));
    }


    /**
     * Writes the generation of every slot for a saved game, whose native layout does not hold the column.
     *
     * @param writer the writer of the state
     */
    void writeSaveForm(@NotNull StateSnapshotWriter writer) {
        requireAttached(this.generations).writeSnapshot(writer);
    }

    /**
     * Reads the generation of every slot back from a saved game ({@link #writeSaveForm}), after its units were loaded, replacing the current ones.
     *
     * @param reader the reader of the state
     * @throws IOException if the state ends early or holds another number of slots
     */
    void readSaveForm(@NotNull StateSnapshotReader reader) throws IOException {
        requireAttached(this.generations).readSnapshot(reader);
    }
}
