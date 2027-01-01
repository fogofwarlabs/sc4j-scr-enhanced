package org.fogofwarlabs.sc4j.screnhanced.script.core;

import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.data.type.constant.*;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Names the constants of the SC:R table definitions that the columns and flags of {@link ScriptDatTables} are named after.
 */
final class ScriptDatNames {
    /**
     * The names of the constants of {@link UnitsDat} by field name.
     */
    static final @NotNull Map<@NotNull String, @NotNull String> UNITS_DAT = Map.ofEntries(
            Map.entry(UnitsDat.FLINGY_TYPE, "FLINGY_TYPE"),
            Map.entry(UnitsDat.FIRST_SUBUNIT, "FIRST_SUBUNIT"),
            Map.entry(UnitsDat.SECOND_SUBUNIT, "SECOND_SUBUNIT"),
            Map.entry(UnitsDat.INFESTED_TYPE, "INFESTED_TYPE"),
            Map.entry(UnitsDat.CONSTRUCTION_IMAGE, "CONSTRUCTION_IMAGE"),
            Map.entry(UnitsDat.INITIAL_DIRECTION, "INITIAL_DIRECTION"),
            Map.entry(UnitsDat.SHIELD_ENABLED, "SHIELD_ENABLED"),
            Map.entry(UnitsDat.SHIELD_AMOUNT, "SHIELD_AMOUNT"),
            Map.entry(UnitsDat.HIT_POINTS, "HIT_POINTS"),
            Map.entry(UnitsDat.ELEVATION_LEVEL, "ELEVATION_LEVEL"),
            Map.entry(UnitsDat.UNKNOWN_BYTE, "UNKNOWN_BYTE"),
            Map.entry(UnitsDat.SUBLABEL, "SUBLABEL"),
            Map.entry(UnitsDat.COMPUTER_IDLE_ORDER, "COMPUTER_IDLE_ORDER"),
            Map.entry(UnitsDat.HUMAN_IDLE_ORDER, "HUMAN_IDLE_ORDER"),
            Map.entry(UnitsDat.RETURN_TO_IDLE_ORDER, "RETURN_TO_IDLE_ORDER"),
            Map.entry(UnitsDat.ATTACK_UNIT_ORDER, "ATTACK_UNIT_ORDER"),
            Map.entry(UnitsDat.ATTACK_MOVE_ORDER, "ATTACK_MOVE_ORDER"),
            Map.entry(UnitsDat.GROUND_WEAPON, "GROUND_WEAPON"),
            Map.entry(UnitsDat.MAXIMUM_GROUND_HITS, "MAXIMUM_GROUND_HITS"),
            Map.entry(UnitsDat.AIR_WEAPON, "AIR_WEAPON"),
            Map.entry(UnitsDat.MAXIMUM_AIR_HITS, "MAXIMUM_AIR_HITS"),
            Map.entry(UnitsDat.COMPUTER_INTERNAL_FLAGS, "COMPUTER_INTERNAL_FLAGS"),
            Map.entry(UnitsDat.FLAGS, "FLAGS"),
            Map.entry(UnitsDat.TARGET_ACQUISITION_RANGE, "TARGET_ACQUISITION_RANGE"),
            Map.entry(UnitsDat.SIGHT_RANGE, "SIGHT_RANGE"),
            Map.entry(UnitsDat.ARMOR_UPGRADE, "ARMOR_UPGRADE"),
            Map.entry(UnitsDat.SIZE_CLASS, "SIZE_CLASS"),
            Map.entry(UnitsDat.ARMOR, "ARMOR"),
            Map.entry(UnitsDat.RIGHT_CLICK_ACTION, "RIGHT_CLICK_ACTION"),
            Map.entry(UnitsDat.READY_SOUND, "READY_SOUND"),
            Map.entry(UnitsDat.WHAT_SOUND_START, "WHAT_SOUND_START"),
            Map.entry(UnitsDat.WHAT_SOUND_END, "WHAT_SOUND_END"),
            Map.entry(UnitsDat.ANNOYED_SOUND_START, "ANNOYED_SOUND_START"),
            Map.entry(UnitsDat.ANNOYED_SOUND_END, "ANNOYED_SOUND_END"),
            Map.entry(UnitsDat.YES_SOUND_START, "YES_SOUND_START"),
            Map.entry(UnitsDat.YES_SOUND_END, "YES_SOUND_END"),
            Map.entry(UnitsDat.PLACEMENT_WIDTH, "PLACEMENT_WIDTH"),
            Map.entry(UnitsDat.PLACEMENT_HEIGHT, "PLACEMENT_HEIGHT"),
            Map.entry(UnitsDat.ADDON_HORIZONTAL_OFFSET, "ADDON_HORIZONTAL_OFFSET"),
            Map.entry(UnitsDat.ADDON_VERTICAL_OFFSET, "ADDON_VERTICAL_OFFSET"),
            Map.entry(UnitsDat.DIMENSION_LEFT, "DIMENSION_LEFT"),
            Map.entry(UnitsDat.DIMENSION_UP, "DIMENSION_UP"),
            Map.entry(UnitsDat.DIMENSION_RIGHT, "DIMENSION_RIGHT"),
            Map.entry(UnitsDat.DIMENSION_DOWN, "DIMENSION_DOWN"),
            Map.entry(UnitsDat.PORTRAIT, "PORTRAIT"),
            Map.entry(UnitsDat.MINERAL_COST, "MINERAL_COST"),
            Map.entry(UnitsDat.GAS_COST, "GAS_COST"),
            Map.entry(UnitsDat.BUILD_TIME, "BUILD_TIME"),
            Map.entry(UnitsDat.REQUIREMENT_INDEX, "REQUIREMENT_INDEX"),
            Map.entry(UnitsDat.GROUP_FLAGS, "GROUP_FLAGS"),
            Map.entry(UnitsDat.SUPPLY_PROVIDED, "SUPPLY_PROVIDED"),
            Map.entry(UnitsDat.SUPPLY_REQUIRED, "SUPPLY_REQUIRED"),
            Map.entry(UnitsDat.SPACE_REQUIRED, "SPACE_REQUIRED"),
            Map.entry(UnitsDat.SPACE_PROVIDED, "SPACE_PROVIDED"),
            Map.entry(UnitsDat.BUILD_SCORE, "BUILD_SCORE"),
            Map.entry(UnitsDat.DESTROY_SCORE, "DESTROY_SCORE"),
            Map.entry(UnitsDat.MAP_STRING_INDEX, "MAP_STRING_INDEX"),
            Map.entry(UnitsDat.BROOD_WAR_FLAG, "BROOD_WAR_FLAG"),
            Map.entry(UnitsDat.AVAILABILITY_FLAGS, "AVAILABILITY_FLAGS")
    );

    /**
     * The names of the constants of {@link WeaponsDat} by field name.
     */
    static final @NotNull Map<@NotNull String, @NotNull String> WEAPONS_DAT = Map.ofEntries(
            Map.entry(WeaponsDat.LABEL, "LABEL"),
            Map.entry(WeaponsDat.FLINGY_TYPE, "FLINGY_TYPE"),
            Map.entry(WeaponsDat.SPECIAL_ATTACK, "SPECIAL_ATTACK"),
            Map.entry(WeaponsDat.TARGET_FLAGS, "TARGET_FLAGS"),
            Map.entry(WeaponsDat.MINIMUM_RANGE, "MINIMUM_RANGE"),
            Map.entry(WeaponsDat.MAXIMUM_RANGE, "MAXIMUM_RANGE"),
            Map.entry(WeaponsDat.DAMAGE_UPGRADE, "DAMAGE_UPGRADE"),
            Map.entry(WeaponsDat.DAMAGE_TYPE, "DAMAGE_TYPE"),
            Map.entry(WeaponsDat.BEHAVIOR, "BEHAVIOR"),
            Map.entry(WeaponsDat.LIFETIME, "LIFETIME"),
            Map.entry(WeaponsDat.EXPLOSION_TYPE, "EXPLOSION_TYPE"),
            Map.entry(WeaponsDat.INNER_SPLASH_RADIUS, "INNER_SPLASH_RADIUS"),
            Map.entry(WeaponsDat.MEDIUM_SPLASH_RADIUS, "MEDIUM_SPLASH_RADIUS"),
            Map.entry(WeaponsDat.OUTER_SPLASH_RADIUS, "OUTER_SPLASH_RADIUS"),
            Map.entry(WeaponsDat.DAMAGE_AMOUNT, "DAMAGE_AMOUNT"),
            Map.entry(WeaponsDat.DAMAGE_BONUS, "DAMAGE_BONUS"),
            Map.entry(WeaponsDat.COOLDOWN, "COOLDOWN"),
            Map.entry(WeaponsDat.DAMAGE_FACTOR, "DAMAGE_FACTOR"),
            Map.entry(WeaponsDat.ATTACK_ANGLE, "ATTACK_ANGLE"),
            Map.entry(WeaponsDat.LAUNCH_SPIN, "LAUNCH_SPIN"),
            Map.entry(WeaponsDat.FORWARD_OFFSET, "FORWARD_OFFSET"),
            Map.entry(WeaponsDat.UPWARD_OFFSET, "UPWARD_OFFSET"),
            Map.entry(WeaponsDat.TARGET_ERROR_MESSAGE, "TARGET_ERROR_MESSAGE"),
            Map.entry(WeaponsDat.ICON, "ICON")
    );

    /**
     * The names of the constants of {@link FlingyDat} by field name.
     */
    static final @NotNull Map<@NotNull String, @NotNull String> FLINGY_DAT = Map.ofEntries(
            Map.entry(FlingyDat.SPRITE, "SPRITE"),
            Map.entry(FlingyDat.TOP_SPEED, "TOP_SPEED"),
            Map.entry(FlingyDat.ACCELERATION, "ACCELERATION"),
            Map.entry(FlingyDat.HALT_DISTANCE, "HALT_DISTANCE"),
            Map.entry(FlingyDat.TURN_RATE, "TURN_RATE"),
            Map.entry(FlingyDat.UNUSED, "UNUSED"),
            Map.entry(FlingyDat.MOVEMENT_CONTROL, "MOVEMENT_CONTROL")
    );

    /**
     * The names of the constants of {@link SpritesDat} by field name.
     */
    static final @NotNull Map<@NotNull String, @NotNull String> SPRITES_DAT = Map.ofEntries(
            Map.entry(SpritesDat.IMAGE, "IMAGE"),
            Map.entry(SpritesDat.HEALTH_BAR_WIDTH, "HEALTH_BAR_WIDTH"),
            Map.entry(SpritesDat.UNUSED, "UNUSED"),
            Map.entry(SpritesDat.VISIBLE, "VISIBLE"),
            Map.entry(SpritesDat.SELECTION_CIRCLE, "SELECTION_CIRCLE"),
            Map.entry(SpritesDat.SELECTION_CIRCLE_OFFSET, "SELECTION_CIRCLE_OFFSET")
    );

    /**
     * The names of the constants of {@link ImagesDat} by field name.
     */
    static final @NotNull Map<@NotNull String, @NotNull String> IMAGES_DAT = Map.ofEntries(
            Map.entry(ImagesDat.GRAPHICS_FILE, "GRAPHICS_FILE"),
            Map.entry(ImagesDat.GRAPHIC_TURNS, "GRAPHIC_TURNS"),
            Map.entry(ImagesDat.CLICKABLE, "CLICKABLE"),
            Map.entry(ImagesDat.FULL_ISCRIPT, "FULL_ISCRIPT"),
            Map.entry(ImagesDat.DRAW_IF_CLOAKED, "DRAW_IF_CLOAKED"),
            Map.entry(ImagesDat.DRAW_FUNCTION, "DRAW_FUNCTION"),
            Map.entry(ImagesDat.COLOR_SHIFT, "COLOR_SHIFT"),
            Map.entry(ImagesDat.ISCRIPT, "ISCRIPT"),
            Map.entry(ImagesDat.SHIELD_OVERLAY, "SHIELD_OVERLAY"),
            Map.entry(ImagesDat.ATTACK_OVERLAY, "ATTACK_OVERLAY"),
            Map.entry(ImagesDat.DAMAGE_OVERLAY, "DAMAGE_OVERLAY"),
            Map.entry(ImagesDat.SPECIAL_OVERLAY, "SPECIAL_OVERLAY"),
            Map.entry(ImagesDat.LANDING_DUST_OVERLAY, "LANDING_DUST_OVERLAY"),
            Map.entry(ImagesDat.LIFTOFF_DUST_OVERLAY, "LIFTOFF_DUST_OVERLAY")
    );

    /**
     * The names of the constants of {@link UpgradesDat} by field name.
     */
    static final @NotNull Map<@NotNull String, @NotNull String> UPGRADES_DAT = Map.ofEntries(
            Map.entry(UpgradesDat.MINERAL_COST, "MINERAL_COST"),
            Map.entry(UpgradesDat.MINERAL_COST_FACTOR, "MINERAL_COST_FACTOR"),
            Map.entry(UpgradesDat.GAS_COST, "GAS_COST"),
            Map.entry(UpgradesDat.GAS_COST_FACTOR, "GAS_COST_FACTOR"),
            Map.entry(UpgradesDat.RESEARCH_TIME, "RESEARCH_TIME"),
            Map.entry(UpgradesDat.RESEARCH_TIME_FACTOR, "RESEARCH_TIME_FACTOR"),
            Map.entry(UpgradesDat.REQUIREMENT_INDEX, "REQUIREMENT_INDEX"),
            Map.entry(UpgradesDat.ICON, "ICON"),
            Map.entry(UpgradesDat.LABEL, "LABEL"),
            Map.entry(UpgradesDat.RACE, "RACE"),
            Map.entry(UpgradesDat.MAXIMUM_LEVEL, "MAXIMUM_LEVEL"),
            Map.entry(UpgradesDat.BROOD_WAR_FLAG, "BROOD_WAR_FLAG")
    );

    /**
     * The names of the constants of {@link TechdataDat} by field name.
     */
    static final @NotNull Map<@NotNull String, @NotNull String> TECHDATA_DAT = Map.ofEntries(
            Map.entry(TechdataDat.MINERAL_COST, "MINERAL_COST"),
            Map.entry(TechdataDat.GAS_COST, "GAS_COST"),
            Map.entry(TechdataDat.RESEARCH_TIME, "RESEARCH_TIME"),
            Map.entry(TechdataDat.ENERGY_COST, "ENERGY_COST"),
            Map.entry(TechdataDat.RESEARCH_REQUIREMENT_INDEX, "RESEARCH_REQUIREMENT_INDEX"),
            Map.entry(TechdataDat.USE_REQUIREMENT_INDEX, "USE_REQUIREMENT_INDEX"),
            Map.entry(TechdataDat.ICON, "ICON"),
            Map.entry(TechdataDat.LABEL, "LABEL"),
            Map.entry(TechdataDat.RACE, "RACE"),
            Map.entry(TechdataDat.RESEARCHED_FLAG, "RESEARCHED_FLAG"),
            Map.entry(TechdataDat.BROOD_WAR_FLAG, "BROOD_WAR_FLAG")
    );

    /**
     * The names of the constants of {@link OrdersDat} by field name.
     */
    static final @NotNull Map<@NotNull String, @NotNull String> ORDERS_DAT = Map.ofEntries(
            Map.entry(OrdersDat.LABEL, "LABEL"),
            Map.entry(OrdersDat.USE_WEAPON_TARGETING, "USE_WEAPON_TARGETING"),
            Map.entry(OrdersDat.UNUSED1, "UNUSED1"),
            Map.entry(OrdersDat.UNUSED2, "UNUSED2"),
            Map.entry(OrdersDat.SUBUNIT_INHERITANCE, "SUBUNIT_INHERITANCE"),
            Map.entry(OrdersDat.UNUSED3, "UNUSED3"),
            Map.entry(OrdersDat.CAN_BE_INTERRUPTED, "CAN_BE_INTERRUPTED"),
            Map.entry(OrdersDat.CAN_BE_LIFTED, "CAN_BE_LIFTED"),
            Map.entry(OrdersDat.CAN_BE_QUEUED, "CAN_BE_QUEUED"),
            Map.entry(OrdersDat.DISABLING_KEEPS_TARGET, "DISABLING_KEEPS_TARGET"),
            Map.entry(OrdersDat.CAN_BE_OBSTRUCTED, "CAN_BE_OBSTRUCTED"),
            Map.entry(OrdersDat.FLEEABLE, "FLEEABLE"),
            Map.entry(OrdersDat.UNUSED4, "UNUSED4"),
            Map.entry(OrdersDat.WEAPON, "WEAPON"),
            Map.entry(OrdersDat.TECHNOLOGY, "TECHNOLOGY"),
            Map.entry(OrdersDat.ANIMATION, "ANIMATION"),
            Map.entry(OrdersDat.HIGHLIGHT, "HIGHLIGHT"),
            Map.entry(OrdersDat.REQUIREMENT_INDEX, "REQUIREMENT_INDEX"),
            Map.entry(OrdersDat.OBSCURED_ORDER, "OBSCURED_ORDER")
    );

    /**
     * The names of the constants of {@link UnitTypeFlags} with their bits; bits without an established meaning are left out.
     */
    static final @NotNull Map<@NotNull String, @NotNull Integer> UNIT_TYPE_FLAGS = Map.ofEntries(
            Map.entry("BUILDING", UnitTypeFlags.BUILDING),
            Map.entry("ADDON", UnitTypeFlags.ADDON),
            Map.entry("FLYER", UnitTypeFlags.FLYER),
            Map.entry("WORKER", UnitTypeFlags.WORKER),
            Map.entry("SUBUNIT", UnitTypeFlags.SUBUNIT),
            Map.entry("FLYING_BUILDING", UnitTypeFlags.FLYING_BUILDING),
            Map.entry("HERO", UnitTypeFlags.HERO),
            Map.entry("REGENERATES_HIT_POINTS", UnitTypeFlags.REGENERATES_HIT_POINTS),
            Map.entry("CLOAKABLE", UnitTypeFlags.CLOAKABLE),
            Map.entry("TWO_UNITS_IN_ONE_EGG", UnitTypeFlags.TWO_UNITS_IN_ONE_EGG),
            Map.entry("POWERUP", UnitTypeFlags.POWERUP),
            Map.entry("RESOURCE_DEPOT", UnitTypeFlags.RESOURCE_DEPOT),
            Map.entry("RESOURCE_CONTAINER", UnitTypeFlags.RESOURCE_CONTAINER),
            Map.entry("ROBOTIC", UnitTypeFlags.ROBOTIC),
            Map.entry("DETECTOR", UnitTypeFlags.DETECTOR),
            Map.entry("ORGANIC", UnitTypeFlags.ORGANIC),
            Map.entry("REQUIRES_CREEP", UnitTypeFlags.REQUIRES_CREEP),
            Map.entry("REQUIRES_PSIONIC_MATRIX", UnitTypeFlags.REQUIRES_PSIONIC_MATRIX),
            Map.entry("BURROWABLE", UnitTypeFlags.BURROWABLE),
            Map.entry("SPELLCASTER", UnitTypeFlags.SPELLCASTER),
            Map.entry("PERMANENT_CLOAK", UnitTypeFlags.PERMANENT_CLOAK),
            Map.entry("IGNORE_SUPPLY_CHECK", UnitTypeFlags.IGNORE_SUPPLY_CHECK),
            Map.entry("MEDIUM_OVERLAYS", UnitTypeFlags.MEDIUM_OVERLAYS),
            Map.entry("LARGE_OVERLAYS", UnitTypeFlags.LARGE_OVERLAYS),
            Map.entry("CAN_MOVE", UnitTypeFlags.CAN_MOVE),
            Map.entry("CAN_TURN", UnitTypeFlags.CAN_TURN),
            Map.entry("INVINCIBLE", UnitTypeFlags.INVINCIBLE),
            Map.entry("MECHANICAL", UnitTypeFlags.MECHANICAL)
    );

    /**
     * The names of the constants of {@link UnitComputerFlags} with their bits; bits without an established meaning are left out.
     */
    static final @NotNull Map<@NotNull String, @NotNull Integer> UNIT_COMPUTER_FLAGS = Map.ofEntries(
            Map.entry("ATTACK_GROUP_IGNORED", UnitComputerFlags.ATTACK_GROUP_IGNORED),
            Map.entry("TOWN_UNIT", UnitComputerFlags.TOWN_UNIT)
    );

    /**
     * The names of the constants of {@link UnitGroupFlags} with their bits; bits without an established meaning are left out.
     */
    static final @NotNull Map<@NotNull String, @NotNull Integer> UNIT_GROUP_FLAGS = Map.ofEntries(
            Map.entry("ZERG", UnitGroupFlags.ZERG),
            Map.entry("TERRAN", UnitGroupFlags.TERRAN),
            Map.entry("PROTOSS", UnitGroupFlags.PROTOSS),
            Map.entry("MEN", UnitGroupFlags.MEN),
            Map.entry("BUILDING", UnitGroupFlags.BUILDING),
            Map.entry("FACTORY", UnitGroupFlags.FACTORY),
            Map.entry("INDEPENDENT", UnitGroupFlags.INDEPENDENT),
            Map.entry("NEUTRAL", UnitGroupFlags.NEUTRAL)
    );

    /**
     * The names of the constants of {@link UnitAvailabilityFlags} with their bits; bits without an established meaning are left out.
     */
    static final @NotNull Map<@NotNull String, @NotNull Integer> UNIT_AVAILABILITY_FLAGS = Map.ofEntries(
            Map.entry("NON_NEUTRAL", UnitAvailabilityFlags.NON_NEUTRAL),
            Map.entry("UNIT_LISTING", UnitAvailabilityFlags.UNIT_LISTING),
            Map.entry("EXPANSION_ONLY", UnitAvailabilityFlags.EXPANSION_ONLY)
    );

    /**
     * The names of the constants of {@link WeaponTargetFlags} with their bits; bits without an established meaning are left out.
     */
    static final @NotNull Map<@NotNull String, @NotNull Integer> WEAPON_TARGET_FLAGS = Map.ofEntries(
            Map.entry("AIR", WeaponTargetFlags.AIR),
            Map.entry("GROUND", WeaponTargetFlags.GROUND),
            Map.entry("MECHANICAL", WeaponTargetFlags.MECHANICAL),
            Map.entry("ORGANIC", WeaponTargetFlags.ORGANIC),
            Map.entry("NON_BUILDING", WeaponTargetFlags.NON_BUILDING),
            Map.entry("NON_ROBOTIC", WeaponTargetFlags.NON_ROBOTIC),
            Map.entry("TERRAIN", WeaponTargetFlags.TERRAIN),
            Map.entry("ORGANIC_OR_MECHANICAL", WeaponTargetFlags.ORGANIC_OR_MECHANICAL),
            Map.entry("OWN", WeaponTargetFlags.OWN)
    );


    private ScriptDatNames() {
    }
}
