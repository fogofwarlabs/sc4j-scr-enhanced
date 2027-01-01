package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.data.type.constant.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/**
 * Tests that {@link ScriptDatNames} names every public constant of the SC:R table and flag classes.
 */
final class ScriptDatNamesTest {
    /**
     * Starts the names of the bits without an established meaning.
     */
    private static final @NotNull String UNNAMED_FLAG_PREFIX = "FLAG_";

    /**
     * Reads the public constants of a type from a class, by name.
     */
    private static <T> @NotNull Map<@NotNull String, @NotNull T> readConstants(@NotNull Class<?> source, @NotNull Class<?> fieldType,
                                                                               @NotNull Class<T> valueType) throws IllegalAccessException {
        Map<String, T> constants = new HashMap<>();

        for (Field field : source.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == fieldType) {
                constants.put(field.getName(), valueType.cast(field.get(null)));
            }
        }

        return constants;
    }

    private static void assertColumns(@NotNull Class<?> source, @NotNull Map<@NotNull String, @NotNull String> names) throws IllegalAccessException {
        Map<String, String> expected = new HashMap<>();

        readConstants(source, String.class, String.class).forEach((name, fieldName) -> expected.put(fieldName, name));

        Assertions.assertEquals(expected, names, source::getSimpleName);
    }

    private static void assertFlags(@NotNull Class<?> source, @NotNull Map<@NotNull String, @NotNull Integer> flags) throws IllegalAccessException {
        Map<String, Integer> expected = readConstants(source, int.class, Integer.class);

        expected.keySet().removeIf(name -> name.startsWith(UNNAMED_FLAG_PREFIX));

        Assertions.assertEquals(expected, flags, source::getSimpleName);
        Assertions.assertEquals(flags.size(), new HashSet<>(flags.values()).size(), source::getSimpleName);
    }


    @Test
    void columns_have_the_names_of_the_table_constants() throws IllegalAccessException {
        assertColumns(UnitsDat.class, ScriptDatNames.UNITS_DAT);
        assertColumns(WeaponsDat.class, ScriptDatNames.WEAPONS_DAT);
        assertColumns(FlingyDat.class, ScriptDatNames.FLINGY_DAT);
        assertColumns(SpritesDat.class, ScriptDatNames.SPRITES_DAT);
        assertColumns(ImagesDat.class, ScriptDatNames.IMAGES_DAT);
        assertColumns(UpgradesDat.class, ScriptDatNames.UPGRADES_DAT);
        assertColumns(TechdataDat.class, ScriptDatNames.TECHDATA_DAT);
        assertColumns(OrdersDat.class, ScriptDatNames.ORDERS_DAT);
    }

    @Test
    void flags_have_the_names_and_bits_of_the_flag_constants() throws IllegalAccessException {
        assertFlags(UnitTypeFlags.class, ScriptDatNames.UNIT_TYPE_FLAGS);
        assertFlags(UnitComputerFlags.class, ScriptDatNames.UNIT_COMPUTER_FLAGS);
        assertFlags(UnitGroupFlags.class, ScriptDatNames.UNIT_GROUP_FLAGS);
        assertFlags(UnitAvailabilityFlags.class, ScriptDatNames.UNIT_AVAILABILITY_FLAGS);
        assertFlags(WeaponTargetFlags.class, ScriptDatNames.WEAPON_TARGET_FLAGS);
    }
}
