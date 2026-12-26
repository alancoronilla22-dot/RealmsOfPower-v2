package com.realms.power;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.util.Vector;

import java.util.*;

public final class RealmsOfPower extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private NamespacedKey weaponKey, tokenKey, arrowKey, slowKey, specialKey, bowKey;
    private final Map<UUID, Long> combatUntil = new HashMap<>(), classCooldown = new HashMap<>();
    private final Map<UUID, Long> slowReady = new HashMap<>();
    private final Set<UUID> specialDamage = new HashSet<>();
    private static final UUID HEALTH_MOD = UUID.fromString("3dc1e879-1222-49ba-9831-bc0100000001");
    private static final UUID SPEED_MOD = UUID.fromString("3dc1e879-1222-49ba-9831-bc0100000002");
    private static final UUID KB_MOD = UUID.fromString("3dc1e879-1222-49ba-9831-bc0100000003");
    private enum Role {
        WARRIOR(Material.SHIELD, "Warrior", "+2 hearts; +5% melee; +10% knockback resistance; -5% speed"),
        ASSASSIN(Material.FEATHER, "Assassin", "-1 heart; +10% speed; /class skill: evasive dash (25s)"),
        MAGE(Material.AMETHYST_SHARD, "Mage", "10% shorter weapon active cooldowns; -10% melee"),
        ARCHER(Material.BOW, "Archer", "+10% bow damage; -10% melee; /class skill: next arrow slows (25s)");
        final Material icon; final String title, detail;
        Role(Material icon, String title, String detail) { this.icon=icon; this.title=title; this.detail=detail; }
    }
    private enum Choice { WEAPON, CLASS }
    private static final class Selection implements InventoryHolder {
        final UUID player;
        final Choice choice;
        final String pending;
        Inventory inventory;
        Selection(Player p, Choice c, String pending) { player=p.getUniqueId(); choice=c; this.pending=pending; }
        @Override public Inventory getInventory() { return inventory; }
    }
    private final Map<UUID, Long> activeCooldown = new HashMap<>();
    private final Map<UUID, Long> secondCooldown = new HashMap<>();
    private final Map<UUID, Long> ultimateCooldown = new HashMap<>();
    private final Map<UUID, Integer> ultimateCharge = new HashMap<>();
    private final Map<UUID, Long> markedUntil = new HashMap<>();
    private final Set<UUID> shielded = new HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        weaponKey = new NamespacedKey(this, "soul_weapon");
        tokenKey = new NamespacedKey(this, "switch_token");
        arrowKey = new NamespacedKey(this, "phantom_arrow");
        slowKey = new NamespacedKey(this, "slowing_arrow");
        specialKey = new NamespacedKey(this, "special_arrow");
        bowKey = new NamespacedKey(this, "bow_arrow");
        Objects.requireNonNull(getCommand("class")).setExecutor(this);
        for (Player p : Bukkit.getOnlinePlayers()) { applyRole(p); refreshWeapon(p); }
        Bukkit.getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("weapon")).setExecutor(this);
        Objects.requireNonNull(getCommand("abilities")).setExecutor(this);
        Objects.requireNonNull(getCommand("rop")).setExecutor(this);
        Objects.requireNonNull(getCommand("rop")).setTabCompleter(this);
        getLogger().info("RealmsOfPower enabled for Paper 1.20.1.");
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) clearRole(p);
        saveConfig();
    }

    private WeaponType getWeapon(Player player) {
        String name = getConfig().getString("players." + player.getUniqueId() + ".weapon");
        return WeaponType.fromString(name);
    }

    private boolean hasRoomForWeapon(Player p) {
        if (p.getInventory().firstEmpty() >= 0) return true;
        for (ItemStack i : p.getInventory().getStorageContents()) if (isSoulWeapon(i)) return true;
        return false;
    }

    private void setWeapon(Player player, WeaponType type) {
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            if (isSoulWeapon(player.getInventory().getItem(i))) player.getInventory().setItem(i, null);
        }
        player.getInventory().addItem(createWeapon(type));
        getConfig().set("players." + player.getUniqueId() + ".weapon", type.name());
        ultimateCharge.remove(player.getUniqueId());
        saveConfig();
        player.sendMessage(ChatColor.GREEN + "Your Soul Weapon is now " + type.display() + ".");
    }

    private void refreshWeapon(Player p) {
        WeaponType selected = getWeapon(p);
        if (selected == null) return;
        for (int i=0; i<p.getInventory().getSize(); i++) {
            ItemStack item=p.getInventory().getItem(i);
            if (itemWeapon(item) == selected) {
                ItemMeta meta=item.getItemMeta();
                meta.setCustomModelData(selected.modelId());
                item.setItemMeta(meta);
                p.getInventory().setItem(i,item);
            }
        }
        if (!hasWeaponInInventory(p, selected) && p.getInventory().firstEmpty() >= 0)
            p.getInventory().addItem(createWeapon(selected));
    }

    private ItemStack createWeapon(WeaponType type) {
        ItemStack item = new ItemStack(type.material());
        ItemMeta meta = item.getItemMeta();
        meta.setCustomModelData(type.modelId());
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + type.display());
        meta.setLore(Arrays.asList(
                ChatColor.GRAY + type.className(),
                ChatColor.DARK_GRAY + "Soulbound combat weapon",
                "",
                ChatColor.YELLOW + (type == WeaponType.PHANTOM_LONGBOW ? "F: " : "Right-click: ") + type.activeOne(),
                ChatColor.YELLOW + (type == WeaponType.PHANTOM_LONGBOW ? "Sneak + right-click: " : "F: ") + type.activeTwo(),
                ChatColor.YELLOW + (type == WeaponType.PHANTOM_LONGBOW ? "Sneak + F: " : "Sneak + right-click: ") + type.ultimate(),
                ChatColor.GRAY + "Use /abilities for details"
        ));
        meta.getPersistentDataContainer().set(weaponKey, PersistentDataType.STRING, type.name());
        item.setItemMeta(meta);
        return item;
    }

    private boolean isSoulWeapon(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(weaponKey, PersistentDataType.STRING);
    }

    private WeaponType itemWeapon(ItemStack item) {
        if (!isSoulWeapon(item)) return null;
        String value = item.getItemMeta().getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        return WeaponType.fromString(value);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        applyRole(p);
        refreshWeapon(p);
        if (role(p) == null) p.sendMessage(ChatColor.LIGHT_PURPLE + "Choose your permanent class with /class.");
        if (getWeapon(p) == null) p.sendMessage(ChatColor.LIGHT_PURPLE + "Choose your permanent Soul Weapon with /weapon.");
        String url = getConfig().getString("resource-pack.url", "").trim();
        String hash = getConfig().getString("resource-pack.sha1", "").trim();
        if (url.startsWith("https://") && hash.matches("[0-9a-fA-F]{40}")) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) p.setResourcePack(url, HexFormat.of().parseHex(hash));
            }, 40L);
        }
    }

    @EventHandler public void onRespawn(PlayerRespawnEvent e) {
        Bukkit.getScheduler().runTask(this, () -> { applyRole(e.getPlayer()); refreshWeapon(e.getPlayer()); });
    }

    private boolean hasWeaponInInventory(Player p, WeaponType type) {
        for (ItemStack item : p.getInventory().getContents()) {
            if (itemWeapon(item) == type) return true;
        }
        return false;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        WeaponType type = itemWeapon(event.getItem());
        if (type == null) return;
        Player p = event.getPlayer();
        if (type == WeaponType.PHANTOM_LONGBOW && getWeapon(p) == type && !p.isSneaking()) return;
        event.setCancelled(true);
        if (getWeapon(p) != type) {
            p.sendMessage(ChatColor.RED + "This is not your selected Soul Weapon.");
            return;
        }
        if (type == WeaponType.PHANTOM_LONGBOW) useSecond(p, type);
        else if (p.isSneaking()) useUltimate(p, type);
        else useActive(p, type);
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        WeaponType type = itemWeapon(player.getInventory().getItemInMainHand());
        if (type == null || getWeapon(player) != type) return;
        event.setCancelled(true);
        if (type == WeaponType.PHANTOM_LONGBOW) { if (player.isSneaking()) useUltimate(player, type); else useActive(player, type); }
        else useSecond(player, type);
    }

    private void useSecond(Player p, WeaponType type) {
        if (!ready(p, secondCooldown, 16, type.activeTwo())) return;
        World w = p.getWorld();
        Location center = p.getLocation();
        switch (type) {
            case INFERNO -> {

                for (LivingEntity target : nearby(p, 3)) if (target instanceof Player && target != p) {
                    target.setFireTicks(Math.min(target.getFireTicks() + 40, 80));
                    abilityDamage(p, target, 2.0);
                }
                w.playSound(center, Sound.ENTITY_BLAZE_SHOOT, .8f, 1.2f);
            }
            case FROSTBITE -> {

                for (LivingEntity target : nearby(p, 4)) if (target instanceof Player && target != p) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 45, 1));
                }
                w.playSound(center, Sound.BLOCK_GLASS_BREAK, .8f, .8f);
            }
            case VOID_REAPER -> {
                for (LivingEntity target : nearby(p, 7)) if (target instanceof Player && target != p) {
                    markedUntil.put(target.getUniqueId(), System.currentTimeMillis() + 5000L);

                }
                w.playSound(center, Sound.ENTITY_ENDERMAN_STARE, .8f, 1.3f);
            }
            case STORMBREAKER -> {
                Player target = null;
                double nearest = 7.0;
                for (Entity entity : p.getNearbyEntities(7, 4, 7)) {
                    if (entity instanceof Player candidate && opponent(p, candidate)) {
                        double distance = candidate.getLocation().distanceSquared(center);
                        if (distance < nearest * nearest) { nearest = Math.sqrt(distance); target = candidate; }
                    }
                }
                if (target != null) {
                    abilityDamage(p, target, 3.0);

                } else p.sendMessage(ChatColor.GRAY + "No opponent is close enough for Chain Spark.");
                w.playSound(center, Sound.ITEM_TRIDENT_THUNDER, .7f, 1.4f);
            }
            case NATURES_WRATH -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, 60, 0));
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 40, 0));

                w.playSound(center, Sound.BLOCK_GRASS_PLACE, .8f, 1.2f);
            }
            case CELESTIAL -> {

                for (LivingEntity target : nearby(p, 3)) if (target instanceof Player && target != p) {
                    Vector push=target.getLocation().toVector().subtract(center.toVector());
                    if (push.lengthSquared()>0.0001) target.setVelocity(push.normalize().multiply(.55).setY(.25));
                }
                w.playSound(center, Sound.BLOCK_BEACON_POWER_SELECT, .8f, 1.5f);
            }
            case PHANTOM_LONGBOW -> {
                Vector retreat=p.getLocation().getDirection().setY(0);
                if (retreat.lengthSquared()>0.0001) p.setVelocity(retreat.normalize().multiply(-.9).setY(.18));
                w.playSound(center, Sound.ENTITY_ENDERMAN_TELEPORT, .6f, 1.6f);
            }
        }
        animate(p, type, 2);
        p.sendMessage(ChatColor.GREEN + type.activeTwo() + " activated.");
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void scaleDamage(EntityDamageByEntityEvent event) {
        Player attacker = attacker(event);
        if (attacker == null || specialDamage.contains(attacker.getUniqueId())) return;
        if (event.getEntity() instanceof Player victim && !opponent(attacker, victim)) return;
        if (event.getDamager() instanceof AbstractArrow arrow && arrow.getPersistentDataContainer().has(specialKey, PersistentDataType.BYTE)) {
            event.setDamage(Math.min(event.getDamage(), arrow.getPersistentDataContainer().getOrDefault(specialKey, PersistentDataType.BYTE,(byte)1) == 2 ? 4.0 : 2.0));
            return;
        }
        Role r=role(attacker);
        if (event.getDamager() instanceof Player) {
            if (r==Role.WARRIOR) event.setDamage(event.getDamage()*1.05);
            if (r==Role.MAGE || r==Role.ARCHER) event.setDamage(event.getDamage()*.9);
        } else if (event.getDamager() instanceof AbstractArrow arrow) {
            if (r==Role.ARCHER && arrow.getPersistentDataContainer().has(bowKey,PersistentDataType.BYTE)) event.setDamage(event.getDamage()*1.1);
            if (arrow.getPersistentDataContainer().getOrDefault(arrowKey, PersistentDataType.BYTE,(byte)0)==2)
                event.setDamage(event.getDamage()*1.05);
        }
    }

    private Player attacker(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p) return p;
        if (e.getDamager() instanceof Projectile a && a.getShooter() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker=attacker(event);
        if (attacker==null || !(event.getEntity() instanceof LivingEntity target) || event.getFinalDamage()<=0) return;
        if (target instanceof Player victim) {
            if (!opponent(attacker,victim)) return;
            long until=System.currentTimeMillis()+15000;
            combatUntil.put(attacker.getUniqueId(),until);
            combatUntil.put(victim.getUniqueId(),until);
        }
        if (specialDamage.contains(attacker.getUniqueId())) return;
        WeaponType type=getWeapon(attacker);
        if (event.getDamager() instanceof AbstractArrow arrow) {
            if (arrow.getPersistentDataContainer().has(specialKey,PersistentDataType.BYTE)) return;
            if (arrow.getPersistentDataContainer().has(slowKey,PersistentDataType.BYTE) && target instanceof Player)
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW,40,0));
            if (type==WeaponType.PHANTOM_LONGBOW && arrow.getPersistentDataContainer().has(arrowKey,PersistentDataType.BYTE)) {
                if (target instanceof Player) charge(attacker);
                if (getConfig().getBoolean("visuals.enabled",true)) target.getWorld().spawnParticle(Particle.PORTAL,target.getLocation().add(0,1,0),3,.15,.2,.15,.01);
            }
            return;
        }
        if (!(event.getDamager() instanceof Player) || type == null || type==WeaponType.PHANTOM_LONGBOW
            || itemWeapon(attacker.getInventory().getItemInMainHand()) != type) return;
        // Passive effects are deliberately small and do not add raw weapon damage.
        switch (type) {
            case INFERNO -> {
                if (Math.random() < 0.12) target.setFireTicks(Math.min(target.getFireTicks() + 30, 60));
                passiveParticle(Particle.FLAME, target.getLocation().add(0, 1, 0), 2, .25, .35, .25, .01);
            }
            case FROSTBITE -> {
                if (Math.random() < 0.12) target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 30, 0));
                passiveParticle(Particle.SNOWFLAKE, target.getLocation().add(0, 1, 0), 2, .3, .3, .3, .01);
            }
            case VOID_REAPER -> attacker.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 30, 0, true, false));
            case STORMBREAKER -> passiveParticle(Particle.ELECTRIC_SPARK, target.getLocation().add(0, 1, 0), 2, .25, .3, .25, .02);
            case NATURES_WRATH -> {
                if (Math.random() < 0.08) attacker.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 40, 0));
                passiveParticle(Particle.VILLAGER_HAPPY, attacker.getLocation().add(0, 1, 0), 2, .3, .3, .3, 0);
            }
            case CELESTIAL -> {
                if (Math.random() < 0.08) attacker.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 50, 0));
                passiveParticle(Particle.END_ROD, attacker.getLocation().add(0, 1, 0), 2, .25, .3, .25, .01);
            }
        }
        if (event.getEntity() instanceof Player) charge(attacker);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isSoulWeapon);
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer != null) {
            String path = "stats." + killer.getUniqueId() + ".kills";
            getConfig().set(path, getConfig().getInt(path) + 1);
            getConfig().set("stats." + victim.getUniqueId() + ".deaths",
                    getConfig().getInt("stats." + victim.getUniqueId() + ".deaths") + 1);
            saveConfig();
            killer.sendMessage(ChatColor.GREEN + "PvP kill! Total kills: " + getConfig().getInt(path));
        }
    }

    private boolean ready(Player p, Map<UUID, Long> cooldowns, int seconds, String label) {
        long now = System.currentTimeMillis();
        long until = cooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (until > now) {
            p.sendMessage(ChatColor.RED + label + " is on cooldown for " + ((until - now + 999) / 1000) + "s.");
            return false;
        }
        if (cooldowns==activeCooldown || cooldowns==secondCooldown || cooldowns==ultimateCooldown || cooldowns==classCooldown)
            combatUntil.put(p.getUniqueId(),Math.max(combatUntil.getOrDefault(p.getUniqueId(),0L),now+15000));
        cooldowns.put(p.getUniqueId(), now + Math.round(seconds * 1000L * (role(p) == Role.MAGE && (cooldowns == activeCooldown || cooldowns == secondCooldown) ? .9 : 1.0)));
        return true;
    }

    private List<LivingEntity> nearby(Player p, double radius) {
        List<LivingEntity> result = new ArrayList<>();
        for (Entity entity : p.getNearbyEntities(radius, radius, radius)) {
            if (entity instanceof LivingEntity living && entity != p && !(entity instanceof ArmorStand) && (!(living instanceof Player other) || opponent(p, other))) result.add(living);
        }
        return result;
    }

    private void useActive(Player p, WeaponType type) {
        if (!ready(p, activeCooldown, 10, type.activeOne())) return;
        World w = p.getWorld();
        Location loc = p.getLocation();
        switch (type) {
            case INFERNO -> {
                Vector dash = loc.getDirection().normalize().multiply(1.15).setY(.25);
                p.setVelocity(dash);

                w.playSound(loc, Sound.ITEM_FIRECHARGE_USE, 1, 1);
            }
            case FROSTBITE -> {
                for (LivingEntity target : nearby(p, 4)) {
                    if (target instanceof Player && target != p) target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 35, 0));
                }
                w.playSound(loc, Sound.BLOCK_GLASS_PLACE, 1, .7f);
            }
            case VOID_REAPER -> {
                Location destination = loc.clone().add(loc.getDirection().normalize().multiply(4));
                destination.setY(loc.getY());
                if (destination.getBlock().isPassable() && destination.clone().add(0, 1, 0).getBlock().isPassable()) {
                    p.teleport(destination);

                    w.playSound(loc, Sound.ENTITY_ENDERMAN_TELEPORT, 1, 1);
                } else p.sendMessage(ChatColor.RED + "There isn't room to Shadow Step there.");
            }
            case STORMBREAKER -> {
                p.setVelocity(loc.getDirection().normalize().multiply(1.3).setY(.2));

                w.playSound(loc, Sound.ITEM_TRIDENT_THUNDER, .8f, 1.4f);
            }
            case NATURES_WRATH -> {
                for (LivingEntity target : nearby(p, 5)) {
                    if (target instanceof Player && target != p) {
                        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 45, 1));

                    }
                }
                w.playSound(loc, Sound.BLOCK_ROOTED_DIRT_BREAK, 1, 1);
            }
            case CELESTIAL -> {
                shielded.add(p.getUniqueId());
                p.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, 60, 0, true, false));

                w.playSound(loc, Sound.BLOCK_BEACON_POWER_SELECT, 1, 1.2f);
                Bukkit.getScheduler().runTaskLater(this, () -> shielded.remove(p.getUniqueId()), 60L);
            }
            case PHANTOM_LONGBOW -> {
                phantomArrow(p, 0, 2.0);
                w.playSound(loc, Sound.ENTITY_ARROW_SHOOT, .8f, 1.2f);
            }
        }
        animate(p, type, 1);
        p.sendMessage(ChatColor.GREEN + type.activeOne() + " activated.");
    }

    private void useUltimate(Player p, WeaponType type) {
        int charge = ultimateCharge.getOrDefault(p.getUniqueId(), 0);
        if (charge < 100) {
            p.sendMessage(ChatColor.RED + "Ultimate charge: " + charge + "/100. Hit players to charge it.");
            return;
        }
        if (!ready(p, ultimateCooldown, 75, type.ultimate())) return;
        ultimateCharge.put(p.getUniqueId(), 0);
        World w = p.getWorld();
        Location center = p.getLocation();
        switch (type) {
            case INFERNO -> {


                for (LivingEntity target : nearby(p, 5)) if (target instanceof Player && target != p) {
                    abilityDamage(p, target, 4.0);
                    target.setFireTicks(40);
                }
                w.playSound(center, Sound.ENTITY_BLAZE_SHOOT, 1, .7f);
            }
            case FROSTBITE -> {

                for (LivingEntity target : nearby(p, 6)) if (target instanceof Player && target != p) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 60, 1));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 25, 0));
                }
                w.playSound(center, Sound.WEATHER_RAIN, 1, .6f);
            }
            case VOID_REAPER -> {

                for (LivingEntity target : nearby(p, 6)) if (target instanceof Player && target != p) {
                    Vector pull = center.toVector().subtract(target.getLocation().toVector());
                    if (pull.lengthSquared()>0.0001) target.setVelocity(pull.normalize().multiply(.45));
                }
                w.playSound(center, Sound.BLOCK_END_PORTAL_SPAWN, .8f, 1.2f);
            }
            case STORMBREAKER -> {
                for (int i = 0; i < 5; i++) {
                    Location strike = center.clone().add((Math.random() - .5) * 8, 0, (Math.random() - .5) * 8);
                    w.strikeLightningEffect(strike);
                    for (Entity e : w.getNearbyEntities(strike, 1.5, 2, 1.5)) if (e instanceof Player target && opponent(p, target)) abilityDamage(p, target, 3.0);
                }
                w.playSound(center, Sound.ITEM_TRIDENT_THUNDER, 1, .8f);
            }
            case NATURES_WRATH -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 0));
                p.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, 100, 0));

                for (Entity e : w.getNearbyEntities(center, 6, 3, 6)) if (e instanceof Player ally && isAllyOrSelf(p, ally)) {
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 80, 0));
                }
                w.playSound(center, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1, 1);
            }
            case CELESTIAL -> {

                for (Entity e : w.getNearbyEntities(center, 6, 3, 6)) if (e instanceof Player ally && isAllyOrSelf(p, ally)) {
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 0));
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 100, 0));
                }
                w.playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 1, 1);
            }
            case PHANTOM_LONGBOW -> {
                phantomArrow(p, 0, 1.0);
                phantomArrow(p, -10, 1.0);
                phantomArrow(p, 10, 1.0);
                w.playSound(center, Sound.ENTITY_ARROW_SHOOT, .8f, .7f);
            }
        }
        animate(p, type, 3);
        p.sendMessage(ChatColor.LIGHT_PURPLE + "ULTIMATE: " + type.ultimate() + "!");
    }

    private boolean isAllyOrSelf(Player caster, Player target) {
        // Team integrations can replace this later; current behavior only buffs the caster.
        return caster.getUniqueId().equals(target.getUniqueId());
    }

    private Role role(Player p) {
        try { return Role.valueOf(getConfig().getString("players."+p.getUniqueId()+".class","")); }
        catch (IllegalArgumentException ex) { return null; }
    }

    private void modifier(Player p, Attribute a, UUID id, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance=p.getAttribute(a);
        if (instance==null) return;
        for (AttributeModifier m : instance.getModifiers()) if (m.getUniqueId().equals(id)) instance.removeModifier(m);
        if (amount!=0) instance.addModifier(new AttributeModifier(id,"realms_class",amount,operation));
    }

    private void clearRole(Player p) {
        modifier(p,Attribute.GENERIC_MAX_HEALTH,HEALTH_MOD,0,AttributeModifier.Operation.ADD_NUMBER);
        modifier(p,Attribute.GENERIC_MOVEMENT_SPEED,SPEED_MOD,0,AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        modifier(p,Attribute.GENERIC_KNOCKBACK_RESISTANCE,KB_MOD,0,AttributeModifier.Operation.ADD_NUMBER);
    }

    private void applyRole(Player p) {
        Role r=role(p);
        modifier(p,Attribute.GENERIC_MAX_HEALTH,HEALTH_MOD,r==Role.WARRIOR?4:r==Role.ASSASSIN?-2:0,AttributeModifier.Operation.ADD_NUMBER);
        modifier(p,Attribute.GENERIC_MOVEMENT_SPEED,SPEED_MOD,r==Role.WARRIOR?-.05:r==Role.ASSASSIN?.1:0,AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        modifier(p,Attribute.GENERIC_KNOCKBACK_RESISTANCE,KB_MOD,r==Role.WARRIOR?.1:0,AttributeModifier.Operation.ADD_NUMBER);
        AttributeInstance h=p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (h!=null && !p.isDead() && p.getHealth()>h.getValue()) p.setHealth(h.getValue());
    }

    private boolean opponent(Player p, Player q) {
        if (p.equals(q) || !p.getWorld().equals(q.getWorld()) || !p.getWorld().getPVP()
            || q.getGameMode()==GameMode.SPECTATOR || q.getGameMode()==GameMode.CREATIVE) return false;
        org.bukkit.scoreboard.Team t=p.getScoreboard().getEntryTeam(p.getName());
        return t==null || t.allowFriendlyFire() || !t.hasEntry(q.getName());
    }

    private void abilityDamage(Player p, LivingEntity target, double value) {
        specialDamage.add(p.getUniqueId());
        try { target.damage(value,p); } finally { specialDamage.remove(p.getUniqueId()); }
    }

    private void charge(Player p) {
        int old=ultimateCharge.getOrDefault(p.getUniqueId(),0);
        int n=Math.min(100,old+Math.max(1,Math.min(100,getConfig().getInt("charge-per-hit",20))));
        ultimateCharge.put(p.getUniqueId(),n);
        if (old<100 && n==100) {
            p.sendMessage(ChatColor.LIGHT_PURPLE+"Ultimate ready!");
            p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,.65f,1.5f);
        }
    }

    private void passiveParticle(Particle particle, Location at, int count, double x, double y, double z, double speed) {
        if (getConfig().getBoolean("visuals.enabled",true)) at.getWorld().spawnParticle(particle,at,count,x,y,z,speed);
    }

    private void animate(Player p, WeaponType type, int mode) {
        boolean ult=mode==3;
        if (!getConfig().getBoolean("visuals.enabled",true)) return;
        Particle particle=switch(type) {
            case INFERNO -> Particle.FLAME;
            case FROSTBITE -> Particle.SNOWFLAKE;
            case VOID_REAPER, PHANTOM_LONGBOW -> Particle.PORTAL;
            case STORMBREAKER -> Particle.ELECTRIC_SPARK;
            case NATURES_WRATH -> Particle.VILLAGER_HAPPY;
            case CELESTIAL -> Particle.END_ROD;
        };
        int steps=ult?4:3;
        int points=Math.max(0,Math.min(ult?12:8,getConfig().getInt(ult?"visuals.ultimate-points":"visuals.active-points",ult?10:6)));
        Location origin=p.getLocation().clone();
        World w=p.getWorld();
        for (int frame=0;frame<steps;frame++) {
            final int f=frame;
            Bukkit.getScheduler().runTaskLater(this,()->{
                if (!p.isOnline() || p.getWorld()!=w) return;
                double radius=.55+f*(ult?.75:.45);
                Location center=origin.clone().add(0,.22+f*.07,0);
                for(int i=0;i<points;i++) {
                    double angle=2*Math.PI*i/points+f*.35;
                    double rr=radius, y=0;
                    switch(type) {
                        case INFERNO -> { if(mode==1) angle=Math.toRadians(p.getLocation().getYaw()+90)+(i/(double)points-.5)*Math.PI; y=.15; }
                        case FROSTBITE -> rr=radius/Math.max(Math.abs(Math.sin(angle)),Math.abs(Math.cos(angle)));
                        case VOID_REAPER -> { rr=radius*(.6+.4*i/points); y=.08*i; }
                        case STORMBREAKER -> { rr=radius*(i%2==0?1:.6); y=(i%2)*.22; }
                        case NATURES_WRATH -> y=.10*Math.sin(angle*3);
                        case CELESTIAL -> y=.22+f*.14;
                        case PHANTOM_LONGBOW -> { if(mode==1) { angle=Math.toRadians(p.getLocation().getYaw()+90); rr=.3+i*.2+f*.4; y=.65; } else y=.3; }
                    }
                    Location at=center.clone().add(Math.cos(angle)*rr,y,Math.sin(angle)*rr);
                    // Use client particle settings, no forced particles or display entities.
                    w.spawnParticle(particle,at,1,0,0,0,0);
                }
            },2L*frame);
        }
    }

    private void phantomArrow(Player p, double yaw, double baseDamage) {
        Vector direction=p.getEyeLocation().getDirection().rotateAroundY(Math.toRadians(yaw));
        Arrow arrow=p.launchProjectile(Arrow.class,direction.multiply(2));
        arrow.setDamage(baseDamage);
        arrow.setCritical(false);
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        arrow.getPersistentDataContainer().set(specialKey,PersistentDataType.BYTE,(byte)(baseDamage==2?2:1));
        arrowTrail(arrow);
        Bukkit.getScheduler().runTaskLater(this,()->{ if (arrow.isValid()) arrow.remove(); },80L);
    }

    private void arrowTrail(AbstractArrow arrow) {
        if (!getConfig().getBoolean("visuals.enabled",true)) return;
        for (long delay=2;delay<=6;delay+=2) Bukkit.getScheduler().runTaskLater(this,()->{
            if(arrow.isValid() && !arrow.isOnGround()) arrow.getWorld().spawnParticle(Particle.PORTAL,arrow.getLocation(),1,0,0,0,0);
        },delay);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void checkBow(EntityShootBowEvent e) {
        if (e.getEntity() instanceof Player p && itemWeapon(e.getBow())==WeaponType.PHANTOM_LONGBOW && getWeapon(p)!=WeaponType.PHANTOM_LONGBOW) {
            e.setCancelled(true);
            p.sendMessage(ChatColor.RED+"This is not your selected Soul Weapon.");
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void onBow(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !(e.getProjectile() instanceof AbstractArrow a)) return;
        if (e.getBow()==null || e.getBow().getType()!=Material.BOW) return;
        a.getPersistentDataContainer().set(bowKey,PersistentDataType.BYTE,(byte)1);
        if (itemWeapon(e.getBow())==WeaponType.PHANTOM_LONGBOW && getWeapon(p)==WeaponType.PHANTOM_LONGBOW) {
            a.getPersistentDataContainer().set(arrowKey,PersistentDataType.BYTE,(byte)(e.getForce()>=.99?2:1));
            arrowTrail(a);
        }
        if (role(p)==Role.ARCHER && slowReady.getOrDefault(p.getUniqueId(),0L)>System.currentTimeMillis()) {
            a.getPersistentDataContainer().set(slowKey,PersistentDataType.BYTE,(byte)1);
            slowReady.remove(p.getUniqueId());
        }
    }

    private void classSkill(Player p) {
        if (role(p)==Role.ASSASSIN) {
            if (!ready(p,classCooldown,25,"Evasive Dash")) return;
            Vector v=p.getLocation().getDirection().setY(0);
            if (v.lengthSquared()>0) p.setVelocity(v.normalize().multiply(.95).setY(.18));
            animate(p,WeaponType.VOID_REAPER,1);
        } else if (role(p)==Role.ARCHER) {
            if (!ready(p,classCooldown,25,"Slowing Arrow")) return;
            slowReady.put(p.getUniqueId(),System.currentTimeMillis()+10000);
            p.sendMessage(ChatColor.GREEN+"Your next bow shot within 10s slows the target.");
        } else p.sendMessage(ChatColor.YELLOW+"This class uses passive bonuses.");
    }

    private String choiceName(Player p, Choice c) {
        return c==Choice.WEAPON ? (getWeapon(p)==null?null:getWeapon(p).name()) : (role(p)==null?null:role(p).name());
    }

    private String tokenId(ItemStack stack, Choice kind) {
        if (stack==null || !stack.hasItemMeta()) return null;
        String id=stack.getItemMeta().getPersistentDataContainer().get(tokenKey,PersistentDataType.STRING);
        if (id==null || !id.matches("[0-9a-f-]{36}")) return null;
        return kind.name().equals(getConfig().getString("tokens."+id)) ? id : null;
    }

    private int findToken(Player p, Choice kind) {
        for(int i=0;i<p.getInventory().getStorageContents().length;i++)
            if(tokenId(p.getInventory().getItem(i),kind)!=null) return i;
        return -1;
    }

    private boolean canSelect(Player p, Choice c) {
        if (combatUntil.getOrDefault(p.getUniqueId(),0L)>System.currentTimeMillis()) {
            p.sendMessage(ChatColor.RED+"Wait 15 seconds after PvP before selecting or switching.");
            return false;
        }
        if (choiceName(p,c)!=null && findToken(p,c)<0) {
            p.sendMessage(ChatColor.RED+"Your "+c.name().toLowerCase(Locale.ROOT)+" is locked. You need a "+tokenName(c)+".");
            return false;
        }
        return true;
    }

    private String tokenName(Choice c) { return c==Choice.WEAPON?"Soul Reforge Token":"Class Rebirth Token"; }

    private void giveToken(Player p, Choice c, CommandSender sender) {
        if(p.getInventory().firstEmpty()<0) { sender.sendMessage("Target needs a free inventory slot."); return; }
        String id=UUID.randomUUID().toString();
        ItemStack item=new ItemStack(c==Choice.WEAPON?Material.ECHO_SHARD:Material.NETHER_STAR);
        ItemMeta meta=item.getItemMeta();
        meta.setDisplayName((c==Choice.WEAPON?ChatColor.LIGHT_PURPLE:ChatColor.GOLD)+tokenName(c));
        meta.setLore(List.of(ChatColor.GRAY+"One successful "+c.name().toLowerCase(Locale.ROOT)+" switch.",
                ChatColor.GRAY+(c==Choice.WEAPON?"Use /weapon change":"Use /class change")));
        meta.getPersistentDataContainer().set(tokenKey,PersistentDataType.STRING,id);
        item.setItemMeta(meta);
        getConfig().set("tokens."+id,c.name());
        saveConfig();
        p.getInventory().addItem(item);
        sender.sendMessage("Gave "+tokenName(c)+" to "+p.getName()+".");
    }

    private ItemStack icon(Material material,String title,String detail) {
        ItemStack i=new ItemStack(material);
        ItemMeta m=i.getItemMeta();
        m.setDisplayName(ChatColor.GOLD+title);
        m.setLore(List.of(ChatColor.GRAY+detail));
        i.setItemMeta(m);
        return i;
    }

    private void openChoice(Player p, Choice c, String pending) {
        if (!canSelect(p,c)) return;
        Selection h=new Selection(p,c,pending);
        h.inventory=Bukkit.createInventory(h,27,pending==null?(c==Choice.WEAPON?"Choose Soul Weapon":"Choose Class"):"Confirm selection");
        if (pending!=null) {
            h.inventory.setItem(11,icon(Material.LIME_WOOL,"Confirm "+pending,choiceName(p,c)==null?"Free first selection":"Consumes exactly one matching token"));
            h.inventory.setItem(15,icon(Material.RED_WOOL,"Cancel","No token consumed"));
        } else if (c==Choice.WEAPON) {
            for(WeaponType t:WeaponType.values()) h.inventory.setItem(10+t.ordinal(),createWeapon(t));
        } else {
            for(Role r:Role.values()) h.inventory.setItem(11+r.ordinal(),icon(r.icon,r.title,r.detail));
        }
        p.openInventory(h.inventory);
    }

    private void commitChoice(Player p, Choice c, String pending) {
        if(!canSelect(p,c) || Objects.equals(choiceName(p,c),pending)) return;
        if(c==Choice.WEAPON && !hasRoomForWeapon(p)) {
            p.sendMessage(ChatColor.RED+"Free an inventory slot before choosing a weapon."); return;
        }
        // Check and consume on the main thread at confirmation, not on opening a menu.
        if(choiceName(p,c)!=null) {
            int slot=findToken(p,c);
            if(slot<0) return;
            ItemStack t=p.getInventory().getItem(slot);
            String id=tokenId(t,c);
            if(id==null) return;
            getConfig().set("tokens."+id,null); // duplicated copies of the same ID cannot be redeemed twice
            if(t.getAmount()==1) p.getInventory().setItem(slot,null);
            else { t.setAmount(t.getAmount()-1); p.getInventory().setItem(slot,t); }
        }
        if(c==Choice.WEAPON) setWeapon(p,WeaponType.valueOf(pending));
        else {
            getConfig().set("players."+p.getUniqueId()+".class",pending);
            slowReady.remove(p.getUniqueId());
            applyRole(p); saveConfig();
            p.sendMessage(ChatColor.GREEN+"Class selected: "+role(p).title+".");
        }
    }

    @EventHandler public void onDrop(PlayerDropItemEvent e) {
        if (isSoulWeapon(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }
    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Selection h)) {
            if (e.getWhoClicked() instanceof Player p && e.getView().getTopInventory().getType()!=InventoryType.CRAFTING) {
                // Soul Weapons cannot be deposited, shift-moved, hotbar-swapped or crafted in other inventories.
                if (isSoulWeapon(e.getCurrentItem()) || isSoulWeapon(e.getCursor())
                    || (e.getHotbarButton()>=0 && isSoulWeapon(p.getInventory().getItem(e.getHotbarButton())))
                    || (e.getClick()==ClickType.SWAP_OFFHAND && isSoulWeapon(p.getInventory().getItemInOffHand()))) e.setCancelled(true);
            } else if (e.getClickedInventory()!=null && e.getClickedInventory().getType()==InventoryType.CRAFTING
                    && (isSoulWeapon(e.getCursor()) || isSoulWeapon(e.getCurrentItem())
                    || (e.getWhoClicked() instanceof Player p && e.getHotbarButton()>=0 && isSoulWeapon(p.getInventory().getItem(e.getHotbarButton()))))) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || !h.player.equals(p.getUniqueId())) return;
        int slot=e.getRawSlot();
        if(slot<0 || slot>=27 || !e.isLeftClick() || e.isShiftClick()) return;
        if(h.pending!=null) {
            if(slot==11) Bukkit.getScheduler().runTask(this,()->{
                if(!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder()!=h) return;
                commitChoice(p,h.choice,h.pending); p.closeInventory();
            });
            else if(slot==15) Bukkit.getScheduler().runTask(this, () -> p.closeInventory());
            return;
        }
        String selected=null;
        if(h.choice==Choice.WEAPON && slot>=10 && slot<10+WeaponType.values().length) selected=WeaponType.values()[slot-10].name();
        if(h.choice==Choice.CLASS && slot>=11 && slot<11+Role.values().length) selected=Role.values()[slot-11].name();
        if(selected==null) return;
        if(selected.equals(choiceName(p,h.choice))) { p.sendMessage(ChatColor.YELLOW+"Already selected. No token used."); return; }
        final String value=selected;
        Bukkit.getScheduler().runTask(this,()->{ if(p.getOpenInventory().getTopInventory().getHolder()==h) openChoice(p,h.choice,value); });
    }
    @EventHandler public void onMenuDrag(InventoryDragEvent e) {
        if(e.getView().getTopInventory().getHolder() instanceof Selection || (isSoulWeapon(e.getOldCursor()) && e.getRawSlots().stream().anyMatch(i->i<e.getView().getTopInventory().getSize()))) e.setCancelled(true);
    }

    private void showAbilities(Player p) {
        WeaponType t=getWeapon(p);
        if(t==null) { p.sendMessage("Choose a Soul Weapon with /weapon."); return; }
        boolean bow=t==WeaponType.PHANTOM_LONGBOW;
        p.sendMessage(ChatColor.GOLD+"=== "+t.display()+" ===");
        p.sendMessage((bow?"F: ":"Right-click: ")+t.activeOne()+" ("+(role(p)==Role.MAGE?"9":"10")+"s)");
        p.sendMessage((bow?"Sneak + right-click: ":"F: ")+t.activeTwo()+" ("+(role(p)==Role.MAGE?"14.4":"16")+"s)");
        p.sendMessage((bow?"Sneak + F: ":"Sneak + right-click: ")+t.ultimate()+" (75s; 100 charge)");
        p.sendMessage("Charge: "+ultimateCharge.getOrDefault(p.getUniqueId(),0)+"/100");
    }
    private void showClass(Player p) {
        Role r=role(p);
        p.sendMessage(r==null?"Choose a class using /class.":ChatColor.GOLD+r.title+": "+ChatColor.GRAY+r.detail);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd=command.getName().toLowerCase(Locale.ROOT);
        if(cmd.equals("rop")) {
            if(!sender.hasPermission("realms.admin")) { sender.sendMessage("No permission."); return true; }
            if(args.length==4 && args[0].equalsIgnoreCase("admin") && args[1].equalsIgnoreCase("token")) {
                Player p=Bukkit.getPlayerExact(args[2]);
                Choice c=args[3].equalsIgnoreCase("weapon")?Choice.WEAPON:args[3].equalsIgnoreCase("class")?Choice.CLASS:null;
                if(p!=null && c!=null) { giveToken(p,c,sender); return true; }
            }
            sender.sendMessage("/rop admin token <online-player> <weapon|class>");
            return true;
        }
        if(!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        String arg=args.length==0?"":args[0].toLowerCase(Locale.ROOT);
        if(cmd.equals("abilities")) { showAbilities(p); return true; }
        if(cmd.equals("weapon")) {
            if(arg.equals("stats")) {
                String path="stats."+p.getUniqueId();
                p.sendMessage("Kills: "+getConfig().getInt(path+".kills")+" | Deaths: "+getConfig().getInt(path+".deaths")); return true;
            }
            if(arg.equals("change") || (arg.isEmpty() && getWeapon(p)==null)) openChoice(p,Choice.WEAPON,null);
            else if(arg.equals("info") || arg.isEmpty()) showAbilities(p);
            else if(arg.equals("recover")) refreshWeapon(p);
            else p.sendMessage("/weapon [info|change|stats|recover]");
            return true;
        }
        if(cmd.equals("class")) {
            if(arg.equals("skill")) classSkill(p);
            else if(arg.equals("change") || (arg.isEmpty() && role(p)==null)) openChoice(p,Choice.CLASS,null);
            else if(arg.equals("info") || arg.isEmpty()) showClass(p);
            else p.sendMessage("/class [info|change|skill]");
            return true;
        }
        return false;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args) {
        if(!sender.hasPermission("realms.admin")) return List.of();
        if(args.length==1) return List.of("admin");
        if(args.length==2) return List.of("token");
        if(args.length==3) return null;
        if(args.length==4) return List.of("weapon","class");
        return List.of();
    }
}
