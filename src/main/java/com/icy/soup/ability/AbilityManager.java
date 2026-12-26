package com.icy.soup.ability;

import com.icy.soup.Soup;
import com.icy.soup.ability.Ability.Type;
import com.icy.soup.hook.BoltHook;
import com.icy.soup.kit.Kit;
import com.icy.soup.lunar.Timer;
import com.icy.soup.spawn.SpawnManager;
import com.icy.soup.util.CC;
import com.icy.soup.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** What the abilities in kits.yml do, and their cooldowns. */
public final class AbilityManager implements Listener {

    /** Metadata on mobs an ability made: the UUID of the player who used it. */
    public static final String OWNER = "soup-owner";
    private static final String SHOT = "soup-ability";
    private static final String FROM = "soup-from";
    private static final Random RANDOM = new Random();

    /** What someone who is out fighting is wearing. */
    private static final class Fighter {
        final Kit kit;

        Fighter(Kit kit) {
            this.kit = kit;
        }
    }

    private final Soup plugin;
    private final TempBlocks blocks;
    private final Map<UUID, Fighter> fighters = new HashMap<>();
    private final Map<UUID, Map<Type, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, Long> told = new HashMap<>();
    /** The next landing doesn't hurt: they were thrown into the air by their own ability. */
    private final Map<UUID, Long> softLanding = new HashMap<>();
    private final Set<Silverfish> swarm = new HashSet<>();
    /** True while an ability deals damage, so that it doesn't count as a sword hit. */
    private boolean dealing;

    public AbilityManager(Soup plugin) {
        this.plugin = plugin;
        this.blocks = new TempBlocks(plugin);
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(blocks, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, blocks::tick, 5L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickWater, 10L, 10L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickSwarm, 20L, 20L);
    }

    public void stop() {
        blocks.clearAll();
        for (Silverfish s : swarm) s.remove();
        swarm.clear();
    }

    // ------------------------------------------------------------------ state

    /** Called with the kit when it is put on, and with null back in spawn. */
    public void setKit(Player player, Kit kit) {
        plugin.perks().clearTimers(player); // their effects are gone too
        if (kit == null) fighters.remove(player.getUniqueId());
        else fighters.put(player.getUniqueId(), new Fighter(kit));
    }

    private Ability ability(Player player, Type type) {
        Fighter f = fighters.get(player.getUniqueId());
        if (f != null) for (Ability a : f.kit.abilities) if (a.type == type) return a;
        return null;
    }

    public boolean has(Player player, Type type) {
        return ability(player, type) != null;
    }

    /** Milliseconds until the first (0) or second (1) ability can be used again. */
    public long left(Player player, int index) {
        Fighter f = fighters.get(player.getUniqueId());
        if (f == null) return 0;
        for (Ability a : f.kit.abilities) if (!a.type.isPassive() && index-- == 0) return left(player, a.type);
        return 0;
    }

    /** The running cooldowns of the kit they are wearing, for Lunar Client. */
    public List<Timer> timers(Player player) {
        List<Timer> out = new ArrayList<>();
        Fighter f = fighters.get(player.getUniqueId());
        if (f != null) for (Ability a : f.kit.abilities) {
            long left = left(player, a.type);
            if (left > 0) out.add(new Timer("soup-" + a.type.name().toLowerCase().replace('_', '-'), left, a.icon));
        }
        return out;
    }

    private long left(Player player, Type type) {
        Map<Type, Long> map = cooldowns.get(player.getUniqueId());
        Long until = map == null ? null : map.get(type);
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    private void startCooldown(Player player, Ability a) {
        cooldowns.computeIfAbsent(player.getUniqueId(), u -> new EnumMap<>(Type.class)).put(a.type, System.currentTimeMillis() + a.cooldown * 1000);
        told.put(player.getUniqueId(), System.currentTimeMillis() + 300); // the second click event of the same click
    }

    /** True, with a message, while it can't be used yet. */
    private boolean cooling(Player player, Ability a) {
        long left = left(player, a.type);
        if (left <= 0) return false;
        long now = System.currentTimeMillis();
        if (told.getOrDefault(player.getUniqueId(), 0L) <= now) {
            told.put(player.getUniqueId(), now + 500);
            plugin.send(player, "Ability-Cooldown", "%time%", CC.clock(left), "%ability%", a.name);
        }
        return true;
    }

    private boolean canUse(Player player) {
        return fighters.containsKey(player.getUniqueId()) && isTarget(player) && !BoltHook.isFrozen(player);
    }

    /** Out of spawn and playing, not staff or a builder. */
    private boolean isTarget(Player player) {
        return !plugin.spawn().isExempt(player) && plugin.spawn().state(player) == SpawnManager.State.FIGHT
                && !plugin.claims().isSpawn(player.getLocation()) && !BoltHook.isVanished(player);
    }

    private List<Player> enemies(Player of, Location around, double radius) {
        List<Player> out = new ArrayList<>();
        for (Player p : around.getWorld().getPlayers()) {
            if (p != of && p.getLocation().distanceSquared(around) <= radius * radius && isTarget(p)) out.add(p);
        }
        return out;
    }

    /** A potion effect on top of the kit's own ones, which come back when it runs out. False if they have a better one. */
    public boolean effect(Player player, PotionEffectType type, int ticks, int amplifier) {
        for (PotionEffect e : player.getActivePotionEffects()) {
            if (!e.getType().equals(type)) continue;
            if (e.getAmplifier() > amplifier || (e.getAmplifier() == amplifier && e.getDuration() >= ticks)) return false;
        }
        player.addPotionEffect(new PotionEffect(type, ticks, amplifier), true);
        Fighter f = fighters.get(player.getUniqueId());
        if (f == null) return true;
        for (PotionEffect own : f.kit.effects) {
            if (!own.getType().equals(type)) continue;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && !player.isDead() && fighters.get(player.getUniqueId()) == f && !player.hasPotionEffect(type)) {
                    player.addPotionEffect(own, true);
                }
            }, ticks + 2L);
        }
        return true;
    }

    private void hurt(Player victim, double damage, Player by) {
        dealing = true;
        try {
            victim.damage(damage, by);
        } finally {
            dealing = false;
        }
    }

    /** Exactly this much health, whatever they wear. */
    private static void exact(EntityDamageByEntityEvent event, Player victim, double health) {
        if (victim.getHealth() <= health) {
            event.setDamage(10_000);
        } else {
            event.setDamage(0);
            victim.setHealth(victim.getHealth() - health);
        }
    }

    // ------------------------------------------------------------------ aiming

    private interface Hit {
        boolean at(Location point);
    }

    /** The last free point in front of the player before a block (or before stop says so). */
    private static Location aim(Player player, double range, Hit stop) {
        Location at = player.getEyeLocation();
        Vector step = at.getDirection().multiply(0.25);
        for (double d = 0; d < range; d += 0.25) {
            Location next = at.clone().add(step);
            if (next.getBlock().getType().isSolid()) return at;
            at = next;
            if (stop != null && stop.at(at)) return at;
        }
        return at;
    }

    private Location aimAtEnemies(Player player, double range) {
        List<Player> near = enemies(player, player.getLocation(), range + 2);
        return aim(player, range, point -> {
            for (Player p : near) if (p.getLocation().add(0, 1, 0).distanceSquared(point) < 1.2) return true;
            return false;
        });
    }

    private static Location ground(Location at) {
        Location l = at.clone();
        for (int i = 0; i < 12 && l.getY() > 1 && !l.getBlock().getRelative(0, -1, 0).getType().isSolid(); i++) l.subtract(0, 1, 0);
        return l;
    }

    // ------------------------------------------------------------------ using them

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        Fighter f = fighters.get(player.getUniqueId());
        ItemStack held = event.getItem();
        if (f == null || Items.isEmpty(held)) return;
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.isCancelled()) return; // the refill sign
        for (Ability a : f.kit.abilities) {
            if (a.item == null || a.item.getType() != held.getType() || a.item.getDurability() != held.getDurability()) continue;
            if (a.type.isPassive() || a.type == Type.BACKSTAB || a.type == Type.FISHING_ROD || a.type == Type.GRAPPLER) return;
            boolean thrown = a.type == Type.ENDERPEARL || a.type == Type.SWITCHEROO;
            if (thrown && canUse(player) && !cooling(player, a)) {
                if (a.type == Type.ENDERPEARL) startCooldown(player, a);
                return; // the game throws it
            }
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, player::updateInventory);
            if (!thrown && canUse(player) && !cooling(player, a) && use(player, a)) startCooldown(player, a);
            return;
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        Fighter f = fighters.get(player.getUniqueId());
        if (f == null || !event.isSneaking()) return;
        for (Ability a : f.kit.abilities) {
            if (a.type.isSneak() && left(player, a.type) <= 0 && canUse(player) && use(player, a)) startCooldown(player, a);
        }
    }

    /** @return false when nothing happened, so no cooldown either */
    private boolean use(Player player, Ability a) {
        Location at = player.getLocation();
        Vector ahead = at.getDirection();
        switch (a.type) {
            case WATER_GUN: {
                Location hit = ground(aimAtEnemies(player, a.number("range", 20)));
                for (int x = -2; x <= 2; x++) {
                    for (int z = -2; z <= 2; z++) {
                        Block b = hit.getBlock().getRelative(x, 0, z);
                        if (b.getRelative(0, -1, 0).getType().isSolid()) blocks.place(b, Material.STATIONARY_WATER, a.ticks("seconds", 4));
                    }
                }
                sound(hit, "SPLASH", 1f);
                for (Player p : enemies(player, hit, 3.5)) {
                    plugin.combat().hit(p, player);
                    effect(p, PotionEffectType.SLOW, a.ticks("slow-seconds", 3), 3);
                }
                return true;
            }
            case DASH: {
                Vector v = ahead.clone().setY(0);
                if (v.lengthSquared() < 0.01) return false;
                player.setVelocity(v.normalize().multiply(a.number("power", 1.6)).setY(0.35));
                sound(at, "FIRE", 1f);
                Set<UUID> burnt = new HashSet<>();
                for (int i = 0; i <= 12; i += 3) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!player.isOnline() || !canUse(player)) return;
                        player.getWorld().playEffect(player.getLocation(), Effect.MOBSPAWNER_FLAMES, 0);
                        for (Player p : enemies(player, player.getLocation(), 2.5)) if (burnt.add(p.getUniqueId())) burn(p, player, a.ticks("fire-seconds", 4));
                    }, i);
                }
                return true;
            }
            case SILVERFISH_SWARM: {
                for (int i = 0; i < (int) a.number("amount", 5); i++) {
                    Silverfish s = player.getWorld().spawn(at.clone().add(RANDOM.nextDouble() - 0.5, 0.2, RANDOM.nextDouble() - 0.5), Silverfish.class);
                    s.setMetadata(OWNER, new FixedMetadataValue(plugin, player.getUniqueId()));
                    s.setCustomName(CC.t(a.name));
                    s.setCustomNameVisible(true);
                    swarm.add(s);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        s.remove();
                        swarm.remove(s);
                    }, a.ticks("seconds", 15));
                }
                tickSwarm();
                effect(player, PotionEffectType.SLOW, a.ticks("slow-seconds", 5), 0);
                return true;
            }
            case ECHO_TELEPORTATION: {
                Location to = aim(player, a.number("range", 25), null);
                while (to.getY() < 255 && to.getBlock().getRelative(0, 1, 0).getType().isSolid()) to.subtract(0, 1, 0);
                if (to.getBlock().getType().isSolid() || plugin.claims().isSpawn(to) || to.distanceSquared(at) < 2) return false;
                to.setX(to.getBlockX() + 0.5);
                to.setY(to.getBlockY());
                to.setZ(to.getBlockZ() + 0.5);
                softLanding(player);
                enemies(player, at, 5).forEach(p -> confuse(p, player, a));
                puff(at);
                if (!player.teleport(to)) return false;
                enemies(player, to, 5).forEach(p -> confuse(p, player, a));
                puff(to);
                sound(to, "ENDERMAN_TELEPORT", 1f);
                return true;
            }
            case STIM_BEACON: {
                Location spot = ground(at.clone().add(ahead.clone().setY(0)));
                if (!blocks.place(spot.getBlock(), Material.BREWING_STAND, a.ticks("seconds", 10))
                        && !blocks.place(at.getBlock(), Material.BREWING_STAND, a.ticks("seconds", 10))) return false;
                int ticks = a.ticks("seconds", 10);
                effect(player, PotionEffectType.INCREASE_DAMAGE, ticks, 0);
                effect(player, PotionEffectType.REGENERATION, ticks, 0);
                effect(player, PotionEffectType.DAMAGE_RESISTANCE, ticks, 0);
                sound(at, "LEVEL_UP", 1.4f);
                return true;
            }
            case ICE_DOME: {
                int r = (int) a.number("radius", 5);
                Block c = at.getBlock();
                for (int x = -r; x <= r; x++) {
                    for (int y = -1; y <= r; y++) {
                        for (int z = -r; z <= r; z++) {
                            double d = Math.sqrt(x * x + y * y + z * z);
                            if (d > r - 1 && d <= r) blocks.place(c.getRelative(x, y, z), Material.PACKED_ICE, a.ticks("dome-seconds", 8));
                        }
                    }
                }
                effect(player, PotionEffectType.INCREASE_DAMAGE, a.ticks("strength-seconds", 5), 1);
                sound(at, "GLASS", 0.8f);
                return true;
            }
            case SMOKE: {
                Location hit = ground(aimAtEnemies(player, a.number("range", 25))).add(0, 0.5, 0);
                if (plugin.claims().isSpawn(hit)) return false;
                double r = a.number("radius", 4);
                sound(hit, "FIZZ", 1f);
                for (int i = 0; i < a.ticks("seconds", 5); i += 5) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        for (int n = 0; n < 12; n++) {
                            hit.getWorld().playEffect(hit.clone().add((RANDOM.nextDouble() - 0.5) * 2 * r, RANDOM.nextDouble() * 2.5,
                                    (RANDOM.nextDouble() - 0.5) * 2 * r), Effect.SMOKE, RANDOM.nextInt(9));
                        }
                        if (!player.isOnline()) return;
                        for (Player p : enemies(player, hit, r)) {
                            plugin.combat().hit(p, player);
                            effect(p, PotionEffectType.SLOW, 40, 1);
                            effect(p, PotionEffectType.CONFUSION, 120, 0);
                            effect(p, PotionEffectType.BLINDNESS, 40, 0);
                        }
                    }, i);
                }
                return true;
            }
            case UPDRAFT:
            case STOMP_LAUNCH: {
                Vector v = player.getVelocity().setY(a.number("power", a.type == Type.UPDRAFT ? 1.1 : 1.5));
                player.setVelocity(v);
                if (a.type == Type.UPDRAFT) softLanding(player);
                else softLanding.remove(player.getUniqueId());
                player.getWorld().playEffect(at, Effect.SMOKE, 4);
                sound(at, "ENDERDRAGON_WINGS", 1.2f);
                return true;
            }
            case STOMP_SLAM: {
                if (at.distance(ground(at)) < 2) return false;
                player.setVelocity(new Vector(0, -a.number("power", 2.5), 0));
                return true;
            }
            case KANGAROO_BOOST: {
                double power = a.number("power", 1.3);
                player.setVelocity(ahead.clone().setY(0).multiply(power).setY(0.75));
                softLanding(player);
                sound(at, "FIREWORK_LAUNCH", 1f);
                return true;
            }
            case WEB_SHOOTER: {
                player.launchProjectile(Snowball.class).setVelocity(ahead.clone().multiply(1.8)); // see onLaunch and onLand
                sound(at, "SHOOT_ARROW", 0.7f);
                return true;
            }
            case FLAME_DUST: {
                double r = a.number("radius", 6);
                for (Player p : enemies(player, at, r)) burn(p, player, a.ticks("seconds", 6));
                effect(player, PotionEffectType.FIRE_RESISTANCE, a.ticks("resistance-seconds", 5), 0);
                for (int i = 0; i < 16; i++) {
                    double t = Math.PI * i / 8;
                    at.getWorld().playEffect(at.clone().add(Math.cos(t) * r / 2, 0.3, Math.sin(t) * r / 2), Effect.MOBSPAWNER_FLAMES, 0);
                }
                sound(at, "FIRE_IGNITE", 1f);
                return true;
            }
            case LIGHTNING_BOLT: {
                Location hit = ground(aimAtEnemies(player, a.number("range", 30)));
                if (plugin.claims().isSpawn(hit)) return false;
                hit.getWorld().strikeLightningEffect(hit);
                for (Player p : enemies(player, hit, a.number("radius", 3))) hurt(p, a.number("damage", 8), player);
                return true;
            }
            default:
                return false;
        }
    }

    private void burn(Player victim, Player by, int ticks) {
        plugin.combat().hit(victim, by);
        victim.setFireTicks(Math.max(victim.getFireTicks(), ticks));
    }

    private void confuse(Player victim, Player by, Ability a) {
        plugin.combat().hit(victim, by);
        effect(victim, PotionEffectType.CONFUSION, a.ticks("seconds", 6), 0);
    }

    private static void puff(Location at) {
        at.getWorld().playEffect(at, Effect.ENDER_SIGNAL, 0);
        for (int i = 0; i < 9; i++) at.getWorld().playEffect(at.clone().add(0, 1, 0), Effect.SMOKE, i);
    }

    private static void sound(Location at, String name, float pitch) {
        try {
            at.getWorld().playSound(at, Sound.valueOf(name), 1f, pitch);
        } catch (IllegalArgumentException ignored) {
            // named differently on newer versions
        }
    }

    // ------------------------------------------------------------------ rods

    @EventHandler(ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        Ability a = ability(player, Type.FISHING_ROD);
        if (a == null) a = ability(player, Type.GRAPPLER);
        if (a == null) return;
        if (!canUse(player) || cooling(player, a)) {
            event.setCancelled(true);
            if (event.getState() != PlayerFishEvent.State.FISHING) event.getHook().remove();
            return;
        }
        if (event.getState() == PlayerFishEvent.State.FISHING) return;
        if (a.type == Type.FISHING_ROD) {
            if (!(event.getCaught() instanceof Player) || !isTarget((Player) event.getCaught()) || event.getCaught() == player) return;
            Player caught = (Player) event.getCaught();
            startCooldown(player, a);
            plugin.combat().hit(caught, player);
            Vector pull = pull(caught.getLocation(), player.getLocation(), a.number("power", 0.22));
            Bukkit.getScheduler().runTask(plugin, () -> caught.setVelocity(pull));
            return;
        }
        Location hook = event.getHook().getLocation();
        boolean stuck = false;
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            stuck |= hook.clone().add(x * 0.4, y * 0.4, z * 0.4).getBlock().getType().isSolid();
        }
        if (!stuck) return;
        startCooldown(player, a);
        softLanding(player);
        player.setVelocity(pull(player.getLocation(), hook, a.number("power", 0.24)));
        sound(player.getLocation(), "BAT_TAKEOFF", 1f);
    }

    /** Further away pulls harder, up to a limit. */
    private static Vector pull(Location from, Location to, double power) {
        Vector v = to.toVector().subtract(from.toVector());
        double distance = v.length();
        if (distance < 0.5) return new Vector(0, 0.3, 0);
        v.normalize().multiply(Math.min(3.2, distance * power));
        return v.setY(Math.min(1.4, v.getY() + 0.3 + distance * 0.02));
    }

    // ------------------------------------------------------------------ projectiles

    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Snowball) || !(event.getEntity().getShooter() instanceof Player)) return;
        Player player = (Player) event.getEntity().getShooter();
        Type type = has(player, Type.SWITCHEROO) ? Type.SWITCHEROO : has(player, Type.WEB_SHOOTER) ? Type.WEB_SHOOTER : null;
        if (type != null) event.getEntity().setMetadata(SHOT, new FixedMetadataValue(plugin, type));
    }

    private static boolean isShot(Entity e, Type type) {
        return e.hasMetadata(SHOT) && e.getMetadata(SHOT).get(0).value() == type;
    }

    @EventHandler
    public void onLand(ProjectileHitEvent event) {
        Projectile ball = event.getEntity();
        if (!isShot(ball, Type.WEB_SHOOTER) || !(ball.getShooter() instanceof Player)) return;
        Player player = (Player) ball.getShooter();
        Ability a = ability(player, Type.WEB_SHOOTER);
        if (a == null) return;
        Location at = ball.getLocation();
        // a step back out of the block it flew into
        if (at.getBlock().getType().isSolid()) at.subtract(ball.getVelocity().normalize());
        List<Player> near = enemies(player, at, 2);
        if (!near.isEmpty()) at = near.get(0).getLocation();
        Block c = at.getBlock();
        int ticks = a.ticks("seconds", 5);
        blocks.place(c.getRelative(0, 1, 0), Material.WEB, ticks);
        for (int[] o : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) blocks.place(c.getRelative(o[0], 0, o[1]), Material.WEB, ticks);
        for (Player p : near) plugin.combat().hit(p, player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player && has((Player) event.getEntity(), Type.RANGE)) {
            event.getProjectile().setMetadata(FROM, new FixedMetadataValue(plugin, event.getEntity().getLocation()));
        }
    }

    // ------------------------------------------------------------------ hits

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (dealing || !(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();
        Entity damager = event.getDamager();

        if (damager instanceof Snowball && isShot(damager, Type.SWITCHEROO)) {
            Player player = (Player) ((Snowball) damager).getShooter();
            Ability a = ability(player, Type.SWITCHEROO);
            if (a == null || player == victim || !isTarget(player) || !isTarget(victim) || left(player, a.type) > 0) return;
            startCooldown(player, a);
            Location mine = player.getLocation();
            Location theirs = victim.getLocation();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline() || !victim.isOnline() || !isTarget(player) || !isTarget(victim)) return;
                player.setFallDistance(0f);
                player.teleport(theirs);
                victim.teleport(mine);
                sound(theirs, "ENDERMAN_TELEPORT", 1f);
                sound(mine, "ENDERMAN_TELEPORT", 1f);
            });
            return;
        }
        if (damager instanceof Arrow && damager.hasMetadata(FROM) && ((Arrow) damager).getShooter() instanceof Player) {
            Player player = (Player) ((Arrow) damager).getShooter();
            Location from = (Location) damager.getMetadata(FROM).get(0).value();
            Ability a = ability(player, Type.RANGE);
            if (a == null || player == victim || from.getWorld() != victim.getWorld()) return;
            int distance = (int) from.distance(victim.getLocation());
            double hearts = Math.min(a.number("max-hearts", 8), a.number("hearts", 1.5) + distance / 10 * a.number("hearts-per-10-blocks", 1));
            exact(event, victim, hearts * 2);
            plugin.send(player, "Archer-Hit", "%blocks%", String.valueOf(distance), "%hearts%", String.valueOf(hearts), "%player%", victim.getName());
            return;
        }
        if (!(damager instanceof Player)) return;
        Player player = (Player) damager;
        Ability stab = ability(player, Type.BACKSTAB);
        if (stab != null && stab.item != null && !Items.isEmpty(player.getItemInHand()) && player.getItemInHand().getType() == stab.item.getType()
                && isBehind(player, victim) && !cooling(player, stab)) {
            startCooldown(player, stab);
            exact(event, victim, stab.number("hearts", 4) * 2);
            sound(victim.getLocation(), "ITEM_BREAK", 1f);
        }
        Ability thorns = ability(victim, Type.THORNS);
        if (thorns != null && isTarget(player)) {
            double back = event.getFinalDamage() * thorns.number("multiplier", 0.25);
            if (back > 0) hurt(player, back, victim);
        }
    }

    /** Both looking the same way, give or take 60 degrees. */
    private static boolean isBehind(Player attacker, Player victim) {
        Vector a = attacker.getLocation().getDirection().setY(0);
        Vector b = victim.getLocation().getDirection().setY(0);
        return a.lengthSquared() > 0 && b.lengthSquared() > 0 && a.normalize().dot(b.normalize()) > 0.5;
    }

    private void softLanding(Player player) {
        softLanding.put(player.getUniqueId(), System.currentTimeMillis() + 8000);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL || !(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getEntity();
        Ability stomp = ability(player, Type.STOMP);
        if (stomp != null && canUse(player)) {
            double damage = Math.min(stomp.number("max-damage", 12), event.getDamage() * stomp.number("multiplier", 1));
            event.setCancelled(true);
            sound(player.getLocation(), "ANVIL_LAND", 1f);
            for (Player p : enemies(player, player.getLocation(), stomp.number("radius", 4))) hurt(p, damage, player);
            return;
        }
        Long until = softLanding.remove(player.getUniqueId());
        if (until != null && until > System.currentTimeMillis()) event.setCancelled(true);
    }

    // ------------------------------------------------------------------ timers

    /** The Fireman can't stand water. */
    private void tickWater() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Material m = p.getLocation().getBlock().getType();
            if ((m == Material.WATER || m == Material.STATIONARY_WATER) && has(p, Type.WATER_WEAKNESS) && canUse(p)
                    && !p.hasPotionEffect(PotionEffectType.POISON)) {
                effect(p, PotionEffectType.POISON, 60, 0);
            }
        }
    }

    private Player owner(Entity swarmling) {
        return swarmling.hasMetadata(OWNER) ? Bukkit.getPlayer((UUID) swarmling.getMetadata(OWNER).get(0).value()) : null;
    }

    private void tickSwarm() {
        for (Silverfish s : new ArrayList<>(swarm)) {
            Player owner = owner(s);
            if (owner == null || s.isDead()) {
                s.remove();
                swarm.remove(s);
                continue;
            }
            Player nearest = null;
            for (Player p : enemies(owner, s.getLocation(), 16)) {
                if (nearest == null || p.getLocation().distanceSquared(s.getLocation()) < nearest.getLocation().distanceSquared(s.getLocation())) nearest = p;
            }
            s.setTarget(nearest);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent event) {
        if (!swarm.contains(event.getEntity()) || event.getTarget() == null) return;
        if (!(event.getTarget() instanceof Player) || event.getTarget() == owner(event.getEntity()) || !isTarget((Player) event.getTarget())) {
            event.setCancelled(true);
        }
    }

    /** Silverfish like to hide in stone. */
    @EventHandler(ignoreCancelled = true)
    public void onHide(EntityChangeBlockEvent event) {
        if (swarm.contains(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent event) {
        if (swarm.contains(event.getEntity())) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    @EventHandler
    public void onUnload(ChunkUnloadEvent event) {
        if (swarm.isEmpty()) return;
        for (Entity e : event.getChunk().getEntities()) if (e instanceof Silverfish && swarm.remove(e)) e.remove();
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        forget(event.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        forget(event.getPlayer());
        told.remove(event.getPlayer().getUniqueId());
    }

    private void forget(Player player) {
        fighters.remove(player.getUniqueId());
        cooldowns.remove(player.getUniqueId());
        softLanding.remove(player.getUniqueId());
    }
}
