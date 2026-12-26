package com.realms.power;

import org.bukkit.Material;

public enum WeaponType {
    INFERNO("Inferno", Material.BLAZE_ROD, "Fire Warrior",
            "Flame Dash", "Fire Ring", "Inferno"),
    FROSTBITE("Frostbite", Material.ICE, "Ice Guardian",
            "Ice Wall", "Frost Pulse", "Blizzard"),
    VOID_REAPER("Void Reaper", Material.IRON_HOE, "Shadow Assassin",
            "Shadow Step", "Void Mark", "Rift"),
    STORMBREAKER("Stormbreaker", Material.TRIDENT, "Thunder Knight",
            "Thunder Dash", "Chain Spark", "Thunderstorm"),
    NATURES_WRATH("Nature's Wrath", Material.DIAMOND_HOE, "Forest Druid",
            "Root Trap", "Nature Shield", "Ancient Roots"),
    CELESTIAL("Celestial", Material.GOLDEN_SWORD, "Light Paladin",
            "Radiant Guard", "Light Burst", "Divine Sanctuary"),
    PHANTOM_LONGBOW("Phantom Longbow", Material.BOW, "Ranged",
            "Phantom Shot", "Shadow Retreat", "Phantom Barrage");

    private final String display;
    private final Material material;
    private final String className;
    private final String activeOne;
    private final String activeTwo;
    private final String ultimate;

    WeaponType(String display, Material material, String className,
               String activeOne, String activeTwo, String ultimate) {
        this.display = display;
        this.material = material;
        this.className = className;
        this.activeOne = activeOne;
        this.activeTwo = activeTwo;
        this.ultimate = ultimate;
    }

    public int modelId() { return 7101 + ordinal(); }

    public String display() { return display; }
    public Material material() { return material; }
    public String className() { return className; }
    public String activeOne() { return activeOne; }
    public String activeTwo() { return activeTwo; }
    public String ultimate() { return ultimate; }

    public static WeaponType fromString(String input) {
        if (input == null) return null;
        String normalized = input.toLowerCase().replace(" ", "_").replace("'", "");
        for (WeaponType type : values()) {
            if (type.name().toLowerCase().equals(normalized)
                    || type.display.toLowerCase().replace(" ", "_").replace("'", "").equals(normalized)) {
                return type;
            }
        }
        return null;
    }
}
