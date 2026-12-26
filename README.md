# RealmsOfPower 2.0 — Paper 1.20.1
Java 17 • Server plugin + optional client resource pack • No Fabric required

## What this project contains
Seven Soul Weapons, four classes, one-time-use switch tokens, persisted choices, five-hit ultimate charge (20 per eligible hit), ability sounds and bounded particle animations, plus a 3D resource pack with bow draw stages. Original six weapons keep their base materials and ability damage values. Mage intentionally modifies active cooldowns; class modifiers change eligible damage, health, speed or knockback. No bosses, economy, shops or levels.

**This is the source project, not a compiled JAR.** The delivered source was reconstructed from the original saved project plus the conversation's compatibility fixes and 20-charge change, not from a live GitHub checkout. Java 17 language syntax was checked, but Paper dependency compilation and in-game tests are still required. If you made further changes in GitHub, compare or back them up before replacing your deployment.

## Build with GitHub Actions
1. Create a NEW repository called RealmsOfPower-v2. Keep your existing Paper plugin repository as a backup (do not use the Fabric client repository).
2. Extract the source ZIP. Upload the files/folders INSIDE it into the repository root, preserving paths. Include build.gradle, settings.gradle, README.md, src, resource-pack and .github/workflows/build.yml. If GitHub hides .github, upload build.yml separately and rename its path to .github/workflows/build.yml after committing.
3. Commit; open Actions > Build RealmsOfPower. Wait for a green build.
4. Download artifact RealmsOfPower-Paper-1.20.1-v2. Extract it and find the JAR under build/libs and the pack under resource-pack (artifact folder layout may vary).
5. If the workflow fails, open the red build step and copy the exact error. Do not install an unverified JAR.
Local alternative: install JDK 17 and Gradle 8.7 and run gradle clean build.

## Upgrade Gravel Host
1. Stop the Paper server and make a backup of the world, plugins/RealmsOfPower directory, and old plugin JAR.
2. Remove ONLY the existing RealmsOfPower JAR from plugins and upload RealmsOfPower-2.0.0.jar. Do not keep two RealmsOfPower JARs.
3. Keep plugins/RealmsOfPower/config.yml and all other data. Existing weapon selections and stats are reused. Old held weapons gain model IDs on reconnect without replacing their other metadata. Old players get a free class selection.
4. Start server. Check console, /plugins, /weapon and /class.
5. Resource pack is a separate ZIP, not a plugin. Test it locally via Options > Resource Packs > Open Pack Folder. Copy ZIP without unpacking; enable it. No Fabric necessary.

### Offer the pack automatically
Host the exact resource-pack ZIP at a stable public direct HTTPS download URL (e.g., attach the ZIP as a GitHub Release asset on your own public repository). Ensure opening the URL downloads the ZIP without signing in. Do not use a GitHub Actions artifact link that requires sign-in or expires. Stop server and edit plugins/RealmsOfPower/config.yml, adding or updating:

```yaml
resource-pack:
  url: 'https://YOUR-DIRECT-PACK-DOWNLOAD-URL'
  sha1: '3b46e621f52029931d44e9e7145e63b68dc83c60'
```

Replace only the placeholder URL. Restart, then reconnect. Players can accept the resource pack prompt; declining does not disable gameplay. Do not configure a competing server.properties resource pack at the same time. If you host a modified ZIP, recalculate SHA-1. No resource-pack hosting has been set up by the source project.

## Classes
| Class | Effects |
|---|---|
| Warrior | +2 hearts, +5% melee damage, +10% knockback resistance, -5% speed |
| Assassin | -1 heart, +10% speed, /class skill gives a short forward dash (25s) |
| Mage | -10% melee damage; 9s and 14.4s active cooldowns instead of 10s and 16s |
| Archer | +10% normal bow arrow damage, -10% melee damage, /class skill arms next bow shot within 10s to slow a player for 2s (25s) |

Class bonuses use fixed-ID modifiers and don't change vanilla reach or attack speed. Other plugins may modify effective attributes. Assassin uses a velocity dash rather than teleporting through walls. Class damage modifiers also apply against mobs.

## Soul Weapons and controls
The original six use right-click for active 1, F (swap hands) for active 2 and sneak+right-click for ultimate.

| Weapon | Material | Model ID | Active 1 / Active 2 / Ultimate |
|---|---|---:|---|
| Inferno | Blaze rod | 7101 | Flame Dash / Fire Ring / Inferno |
| Frostbite | Ice | 7102 | Ice Wall (slow pulse, not physical blocks) / Frost Pulse / Blizzard |
| Void Reaper | Iron hoe | 7103 | Shadow Step / Void Mark / Rift |
| Stormbreaker | Trident | 7104 | Thunder Dash / Chain Spark / Thunderstorm |
| Nature's Wrath | Diamond hoe | 7105 | Root Trap / Nature Shield / Ancient Roots |
| Celestial | Golden sword | 7106 | Radiant Guard / Light Burst / Divine Sanctuary |
| Phantom Longbow | Bow | 7107 | Phantom Shot / Shadow Retreat / Phantom Barrage |

The Phantom Longbow retains vanilla bow drawing and normal arrow consumption; normal fully drawn tagged arrows receive +5% damage. F launches a low-damage magical arrow (raw damage capped at 4 HP); sneak+right-click retreats; sneak+F launches three spread arrows (raw damage capped at 2 HP each). Magical arrows cannot be picked up and expire after 4 seconds. Normal successful PvP bow hits charge the ultimate. Ability damage does not add charge. Mage affects active cooldowns only; ultimate remains 75s. Class Archer affects ordinary bow arrows, not ability projectiles.

## Selections and tokens
* /weapon and /class: initial free selection; once chosen, shows info instead.
* /weapon change and /class change: requires a valid matching token.
* /weapon info, /class info, /abilities, /weapon stats.
* /weapon recover: refresh model data or recover a missing selected weapon if space exists.
* /class skill: Assassin dash or Archer slow arrow. Warrior/Mage have passive effects.
* /rop admin token <online-player> weapon: issue one Soul Reforge Token (echo shard).
* /rop admin token <online-player> class: issue one Class Rebirth Token (nether star).

Only operators or realms.admin can issue tokens. Each token contains a unique persistent ID recorded in config.yml. Cancellation, choosing the same option, lack of inventory space, or PvP lockout does not consume a token. Confirming an eligible switch consumes the item and revokes the ID. A duplicate of a redeemed ID cannot be used again. The selection menu rechecks eligibility on confirmation. Switches are locked for 15 seconds after PvP or skill activation; existing cooldowns remain; weapon switch resets ultimate charge. Old /rop admin give bypass is intentionally removed. Soul Weapons are protected from dropping, deposit into containers and death drops; respawn/join restores missing selected weapon if inventory has a free slot. Previously stored or duplicated legacy items may still exist; this is not a comprehensive anti-dupe plugin.

## Visuals and configuration
The pack contains 7 small textures, low-poly element models and 3 bow draw stages. Ability visual patterns differ by weapon (fire fan, frost square, void spiral, lightning zigzag, nature wave, rising light, phantom trail), with 3 short frames for an active and 4 for an ultimate. Defaults: 18 particles per active, 40 per ultimate, 2–3 per passive/hit, 3 extra per bow projectile. Stormbreaker's original visual lightning and skill sounds are retained. No shaders, display entities, camera shake or permanent loops. Player particle settings still apply. FPS/TPS not benchmarked.

Optional config keys (merge with existing config, do not replace player data):
```yaml
charge-per-hit: 20
visuals:
  enabled: true
  active-points: 6
  ultimate-points: 10
```
Active points clamp to 0–8 per frame; ultimate points to 0–12. Disable extra particles with enabled: false. Stormbreaker lightning and sounds are not governed by this option.

## Test before public launch
- Verify the new JAR loads on Paper 1.20.1 Java 17 and legacy player UUIDs/weapon stats persist.
- Test each class and all seven weapons with two players and normal gear; check 5 accepted PvP hits, cooldowns and ability effects.
- Test free first selection, locked /weapon and /class, no-token change, matching/wrong token, same choice, cancel, successful confirmation, cloned ID and reconnect/restart.
- Verify full inventory, death, keepInventory, menu shift/drag/hotbar moves and storage behavior.
- Test vanilla bow, draw states, two hands, regular ice/blaze rod/trident, and all 7 custom models. Thrown trident stays vanilla and held transforms may need tuning.
- Test nearby PvP with multiple players, lower particles if needed.
- The prior plugin's Void Mark is still a cosmetic/recorded mark, no new damage bonus. Nature/Celestial support remains self-only. The Frostbite wall remains a visual/control effect, not real blocks. No guild or region plugin integration was added.
- Host protection: direct damage uses Bukkit events; world PvP and scoreboard friendly-fire checks guard player-targeted effects. Non-damage ability effects still need testing with your region/claim protection plugins; do not assume they obey every third-party protected region. Test in a staging world first.
- Resource-pack conflicts: only one server pack should provide these item model overrides; merge carefully with any existing custom-item pack. CustomModelData 7101–7107 are reserved for this plugin.
