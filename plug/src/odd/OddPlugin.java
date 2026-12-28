package odd;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import io.papermc.paper.event.player.*;
import net.kyori.adventure.util.TriState;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.*;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.entity.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.entity.data.GeyserEntityDataTypes;
import org.geysermc.geyser.api.entity.property.type.*;

/** The odd zombies: real zombies, made invisible, each wearing a body of its own. Seven ordinary ones, and four with a trick: Half gone falls apart; Head in Hand sleeps until you are close; the Sleeper lies buried until you are closer still; the Rooted stands like a dead tree, then tears his feet loose. */
public class OddPlugin extends JavaPlugin implements Listener {
    private static final UUID PACK = UUID.fromString("2e8b5d17-90c4-4a6f-8d21-b7f3c05a9e46");
    private static final int PORT = Integer.getInteger("oddzombies.port", 8777);     // only reachable from this computer
    private static final double ASLEEP = 10, AWAKE = 35;                            // how far off Head in Hand notices people; 35 is any zombie
    private static final double STEP = 4.5, SMALL = .35; private static final int CLIMB = 44, STAND = 8;     // the Sleeper: how close is too close, his size while buried, ticks to climb out, ticks he stands before he comes
    private static final double REACH = 5.5; private static final int TEAR = 36;                               // the Rooted: how close is too close, ticks to tear loose
    private static final List<String> SPECIAL = List.of("halfgone", "headinhand", "sleeper", "rooted"), PLAIN = List.of("torntee", "overalls", "undershirt", "checkedshirt", "bigshirt", "rolledoveralls", "outgrown");
    private static final Map<String, String> NAMES = Map.ofEntries(Map.entry("halfgone", "Half Gone"), Map.entry("headinhand", "Head in Hand"), Map.entry("sleeper", "The Sleeper"), Map.entry("rooted", "The Rooted"), Map.entry("torntee", "Torn Tee"), Map.entry("overalls", "Overalls"), Map.entry("undershirt", "Undershirt"), Map.entry("checkedshirt", "Checked Shirt"), Map.entry("bigshirt", "Big Shirt"), Map.entry("rolledoveralls", "Rolled Overalls"), Map.entry("outgrown", "Outgrown"));
    private static boolean baby(String kind) { return PLAIN.indexOf(kind) > 3; }
    private final Random random = new Random();
    private static final class Gone { String kind; Zombie mob; Body body; int alert, state = 2, climb; byte flags; boolean chase, held; Player woke; final Map<UUID, Integer> plain = new HashMap<>(); }
    private final Map<UUID, Gone> herd = new LinkedHashMap<>(); private final List<Body> heaps = new ArrayList<>();
    private final Map<UUID, String> ids = new ConcurrentHashMap<>();              // the Geyser extension reads this
    private final Set<UUID> hasPack = new HashSet<>(); private final Map<String, Rig> rigs = new LinkedHashMap<>(); private HttpServer web; private byte[] pack, hash; private volatile String packUrl; private EntityDataAccessor<Byte> flagSlot;

    @Override public void onEnable() {
        saveDefaultConfig();
        try (var in = new BufferedReader(new InputStreamReader(getResource("rig.txt"))); var z = getResource("oddzombies-java.zip")) {
            var lines = in.lines().toList(); for (var ks : List.of(SPECIAL, PLAIN)) for (String k : ks) rigs.put(k, new Rig(k, lines)); pack = z.readAllBytes(); hash = MessageDigest.getInstance("SHA-1").digest(pack);
            var f = net.minecraft.world.entity.Entity.class.getDeclaredField("DATA_SHARED_FLAGS_ID"); f.setAccessible(true);
            @SuppressWarnings("unchecked") var slot = (EntityDataAccessor<Byte>) f.get(null); flagSlot = slot;
        } catch (Exception e) { throw new IllegalStateException(e); }
        System.getProperties().put("oddzombies.ids", ids);
        for (World w : getServer().getWorlds()) for (Entity e : w.getEntities()) for (String k : rigs.keySet()) if (e.getScoreboardTags().contains(k) || e.getScoreboardTags().contains(k + "_part")) e.remove();
        getServer().getPluginManager().registerEvents(this, this); getServer().getScheduler().runTaskTimer(this, this::tick, 1, 1); checkPack();
    }
    @Override public void onDisable() { if (web != null) web.stop(0); clear(); heaps.forEach(Body::remove); System.getProperties().remove("oddzombies.ids"); }
    private void clear() { for (Gone g : List.copyOf(herd.values())) { g.body.remove(); g.mob.remove(); } herd.clear(); ids.clear(); heaps.forEach(Body::remove); heaps.clear(); }

    private Gone make(String kind, Location at) {
        Gone g = new Gone(); g.kind = kind; boolean sleeper = kind.equals("headinhand"), buried = kind.equals("sleeper"), rooted = kind.equals("rooted"); double health = kind.equals("halfgone") ? 26 : rooted ? 30 : 20; if (buried || rooted) g.state = 0;
        at.getWorld().spawn(at, Zombie.class, CreatureSpawnEvent.SpawnReason.CUSTOM, false, e -> {
            Zombie z = (Zombie) e; if (baby(kind)) z.setBaby(); else z.setAdult(); z.setCanBreakDoors(false); z.setPersistent(false); z.addScoreboardTag(kind); z.setCanPickupItems(false); z.getEquipment().clear(); z.setShouldBurnInDay(false);   // so he can be tried by day
            z.setDespawnInPeacefulOverride(TriState.FALSE); z.setInvisible(true); z.setRemoveWhenFarAway(false);
            set(z, Attribute.MAX_HEALTH, health); z.setHealth(health); if (sleeper) nap(z, true); if (buried) bury(z, true); if (rooted) root(z, true); set(z, Attribute.SPAWN_REINFORCEMENTS, 0); ids.put(z.getUniqueId(), kind); g.mob = z; g.body = null;
            herd.put(z.getUniqueId(), g);
        });
        if (!g.mob.isValid()) { herd.remove(g.mob.getUniqueId()); ids.remove(g.mob.getUniqueId()); return null; }
        g.body = new Body(this, g.mob, rigs.get(kind)); for (Player p : at.getWorld().getPlayers()) if (pieces(p)) g.body.show(p);
        return g;
    }
    /** Asleep he notices less and shuffles more slowly. */
    private static void nap(Zombie z, boolean on) { set(z, Attribute.FOLLOW_RANGE, on ? ASLEEP : AWAKE); set(z, Attribute.MOVEMENT_SPEED, on ? .17 : .23); }
    /** Buried he can't move, be pushed or make a sound, and is small, so nothing but the hand can be hit. */
    private static void bury(Zombie z, boolean on) { z.setAware(!on); z.setSilent(on); z.setCollidable(!on); set(z, Attribute.KNOCKBACK_RESISTANCE, on ? 1 : 0); set(z, Attribute.SCALE, on ? SMALL : 1); }
    /** Rooted he can't move, turn, be pushed or make a sound, but he is his full size, so all of him can be hit. Loose, he is slow and hard to shove. */
    private static void root(Zombie z, boolean on) { z.setAware(!on); z.setSilent(on); z.setCollidable(!on); set(z, Attribute.KNOCKBACK_RESISTANCE, on ? 1 : .5); set(z, Attribute.MOVEMENT_SPEED, .19); }
    private void wake(Gone g, Player by) {
        if (g.state != 0) return;
        g.state = 1; g.climb = 0; g.woke = by; Location at = g.mob.getLocation(); at.getWorld().playSound(at, Sound.ENTITY_ZOMBIE_AMBIENT, 1.2f, .6f); at.getWorld().playSound(at, g.kind.equals("rooted") ? Sound.BLOCK_WOOD_BREAK : Sound.BLOCK_ROOTED_DIRT_BREAK, 1, .7f);
        for (UUID u : g.plain.keySet()) g.plain.put(u, 10);
    }
    private void climb(Gone g) {
        boolean rooted = g.kind.equals("rooted"); double near = rooted ? REACH : STEP; int up = rooted ? TEAR : CLIMB;
        if (g.state == 0) {
            if ((g.mob.getEntityId() + getServer().getCurrentTick()) % 4 != 0) return;
            for (Player p : g.mob.getWorld().getPlayers()) if (p.getGameMode() != GameMode.SPECTATOR && !p.isDead() && p.getLocation().distanceSquared(g.mob.getLocation()) < near * near && g.mob.hasLineOfSight(p)) { wake(g, p); return; }
            return;
        }
        g.climb++; Location at = g.mob.getLocation(); g.body.rise(Math.min(1, g.climb / (double) up));
        if (rooted && (g.climb == 13 || g.climb == 24)) {                         // first his right foot, then his left
            at.getWorld().playSound(at, Sound.BLOCK_ROOTS_BREAK, 1.2f, .7f); at.getWorld().playSound(at, Sound.BLOCK_WOOD_BREAK, .7f, .6f);
            at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, .15, 0), 16, .35, .1, .35, Material.MANGROVE_ROOTS.createBlockData()); at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, .15, 0), 10, .35, .1, .35, at.clone().add(0, -.5, 0).getBlock().getBlockData());
        }
        if (!rooted && g.climb % 4 == 0 && g.climb <= CLIMB) {
            set(g.mob, Attribute.SCALE, Math.min(1, SMALL + (1 - SMALL) * g.climb / CLIMB)); var under = at.clone().add(0, -.5, 0).getBlock().getBlockData();
            at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, .15, 0), 12, .4, .1, .4, under);
            if (g.climb % 8 == 0 && g.climb < 36) at.getWorld().playSound(at, Sound.BLOCK_ROOTED_DIRT_BREAK, .8f, .7f + g.climb * .008f);
        }
        if (g.climb < up + STAND) return;
        g.state = 2; if (rooted) root(g.mob, false); else bury(g.mob, false); g.mob.setAware(!g.held); Player p = g.woke; g.woke = null;
        if (p != null && p.isOnline() && p.getWorld() == g.mob.getWorld() && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)) g.mob.setTarget(p);
        for (UUID u : g.plain.keySet()) g.plain.put(u, 10);
    }
    private static void set(LivingEntity e, Attribute a, double v) { AttributeInstance i = e.getAttribute(a); if (i != null) i.setBaseValue(v); }

    private void tick() {
        heaps.removeIf(h -> !h.tick(false));
        for (Gone g : List.copyOf(herd.values())) {
            if (g.body == null) continue;
            if (!g.mob.isValid()) { if (!g.mob.isDead()) { g.body.remove(); forget(g); } else if (herd.containsKey(g.mob.getUniqueId())) { g.body.remove(); forget(g); } continue; }
            if (!g.mob.isInvisible()) g.mob.setInvisible(true);
            if (g.state < 2) climb(g);
            boolean chase = g.mob.getTarget() != null;
            if (g.kind.equals("headinhand")) {                                    // three quiet seconds and he nods off again
                boolean was = g.alert > 0; g.alert = chase ? 60 : Math.max(0, g.alert - 1); chase = g.alert > 0;
                if (chase != was) { nap(g.mob, !chase); g.body.wake(chase); if (chase) g.mob.getWorld().playSound(g.mob.getLocation(), Sound.ENTITY_ZOMBIE_AMBIENT, 1, .7f); }
            }
            g.body.tick(chase); byte f = flags(g.mob); boolean news = f != g.flags || chase != g.chase; g.flags = f; g.chase = chase;
            for (var it = g.plain.entrySet().iterator(); it.hasNext(); ) {        // players without the pieces are told he is not invisible
                var e = it.next(); Player p = Bukkit.getPlayer(e.getKey()); if (p == null) { it.remove(); continue; }
                int wait = e.getValue(); if (wait > 0) e.setValue(wait - 1);
                if (news || wait == 9 || wait == 5 || wait == 1) tell(g, p);
            }
        }
    }
    private void forget(Gone g) { herd.remove(g.mob.getUniqueId()); ids.remove(g.mob.getUniqueId()); }
    private byte flags(Entity e) { return ((CraftEntity) e).getHandle().getEntityData().get(flagSlot); }
    private void tell(Gone g, Player p) {
        byte seen = g.state == 0 && g.kind.equals("sleeper") && !bedrock(p) ? g.flags : (byte) (g.flags & ~0x20);      // without the pieces there is no hand to show, so he stays hidden
        ((CraftPlayer) p).getHandle().connection.send(new ClientboundSetEntityDataPacket(g.mob.getEntityId(), List.of(SynchedEntityData.DataValue.create(flagSlot, seen))));
        if (bedrock(p)) Phone.tell(p, g.kind, g.mob.getEntityId(), g.body.stage(), g.chase, g.state);
    }
    private static boolean bedrock(Player p) { return Bukkit.getPluginManager().isPluginEnabled("Geyser-Spigot") && Phone.uses(p); }
    private static final class Phone {
        static boolean uses(Player p) { return GeyserApi.api().connectionByUuid(p.getUniqueId()) != null; }
        static void tell(Player p, String kind, int id, int stage, boolean chase, int state) {
            var c = GeyserApi.api().connectionByUuid(p.getUniqueId()); if (c == null) return;
            var z = c.entities().byJavaId(id); if (z == null) return;
            if (System.getProperties().get("oddzombies." + kind + ".chase") instanceof GeyserBooleanEntityProperty b) z.updatePropertiesBatched(u -> { u.update(b, chase); if (kind.equals("halfgone") && System.getProperties().get("oddzombies.halfgone.stage") instanceof GeyserIntEntityProperty s) u.update(s, stage); if (System.getProperties().get("oddzombies." + kind + ".state") instanceof GeyserIntEntityProperty q) u.update(q, state); });
            z.override(GeyserEntityDataTypes.SCALE, 1f); if (baby(kind)) { z.override(GeyserEntityDataTypes.WIDTH, .5f); z.override(GeyserEntityDataTypes.HEIGHT, 1.1f); }
            if (kind.equals("sleeper")) { z.override(GeyserEntityDataTypes.WIDTH, state == 0 ? 1.4f : .6f); z.override(GeyserEntityDataTypes.HEIGHT, state == 0 ? .7f : 1.95f); }
            if (stage == 3) { z.override(GeyserEntityDataTypes.WIDTH, .9f); z.override(GeyserEntityDataTypes.HEIGHT, .7f); }
        }
    }
    private boolean pieces(Player p) { return hasPack.contains(p.getUniqueId()) && !bedrock(p); }
    @EventHandler public void onTrack(PlayerTrackEntityEvent e) { Gone g = herd.get(e.getEntity().getUniqueId()); if (g != null && !pieces(e.getPlayer())) g.plain.put(e.getPlayer().getUniqueId(), 10); }
    @EventHandler public void onUntrack(PlayerUntrackEntityEvent e) { Gone g = herd.get(e.getEntity().getUniqueId()); if (g != null) g.plain.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void onJoin(PlayerJoinEvent e) { hasPack.remove(e.getPlayer().getUniqueId()); offerPack(e.getPlayer()); }
    private void offerPack(Player p) { String url = packUrl; if (url != null && !bedrock(p)) p.addResourcePack(PACK, url, hash, "This lets you see the odd zombies properly.", false); }
    /** Java players are only sent to the address if it holds exactly the pack this plugin was built with. Until then they see plain zombies. */
    private void checkPack() {
        String set = getConfig().getString("java-pack-url"), url = set == null ? "" : set.trim(); packUrl = null;
        if (web != null) { web.stop(0); web = null; }
        if (url.isEmpty()) { getLogger().info("No java-pack-url, so Java players see plain zombies"); return; }
        if (url.equals("local")) try {
            web = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
            web.createContext("/oddzombies.zip", x -> { x.getResponseHeaders().set("Content-Type", "application/zip"); x.sendResponseHeaders(200, pack.length); try (OutputStream o = x.getResponseBody()) { o.write(pack); } }); web.start();
            url = "http://127.0.0.1:" + PORT + "/oddzombies.zip";
        } catch (IOException e) { getLogger().warning("Could not serve the Java pack: " + e.getMessage()); return; }
        String at = url;
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            String wrong;
            try (var http = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL).connectTimeout(java.time.Duration.ofSeconds(15)).build()) {
                var r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(at)).timeout(java.time.Duration.ofSeconds(30)).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
                wrong = r.statusCode() != 200 ? "it answered " + r.statusCode() : Arrays.equals(r.body(), pack) ? null : "it holds a different file";
            } catch (Exception e) { wrong = e.getClass().getSimpleName() + " " + e.getMessage(); }
            String why = wrong; if (!isEnabled()) return;
            getServer().getScheduler().runTask(this, () -> {
                if (why == null) { packUrl = at; getLogger().info("Java pack checked and ready"); Bukkit.getOnlinePlayers().stream().filter(p -> !hasPack.contains(p.getUniqueId())).forEach(this::offerPack); }
                else getLogger().warning("Java pack not used: " + why + ". Java players see plain zombies. Fix it, then type: zombies pack");
            });
        });
    }
    @EventHandler public void onPack(PlayerResourcePackStatusEvent e) {
        if (!PACK.equals(e.getID())) return;
        Player p = e.getPlayer(); getLogger().info("Java pack: " + e.getStatus());
        if (e.getStatus() != PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) return;
        hasPack.add(p.getUniqueId());
        for (Gone g : herd.values()) if (g.body != null) { if (g.plain.remove(p.getUniqueId()) != null) ((CraftPlayer) p).getHandle().connection.send(new ClientboundSetEntityDataPacket(g.mob.getEntityId(), List.of(SynchedEntityData.DataValue.create(flagSlot, flags(g.mob))))); g.body.show(p); }
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) { hasPack.remove(e.getPlayer().getUniqueId()); for (Gone g : herd.values()) { g.plain.remove(e.getPlayer().getUniqueId()); if (g.body != null) g.body.hide(e.getPlayer()); } }

    // ---- fighting: the game itself decides hits and damage, this only keeps the body up to date
    @EventHandler public void onSwing(PrePlayerAttackEntityEvent e) {            // while he crawls, his whole length can be hit
        if (!(e.getAttacked() instanceof Interaction)) return;
        for (Gone g : herd.values()) if (g.body != null && g.body.is(e.getAttacked())) { e.setCancelled(true); e.getPlayer().attack(g.mob); return; }
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onHurt(EntityDamageEvent e) {
        Gone g = herd.get(e.getEntity().getUniqueId()); if (g == null || g.body == null) return;
        g.body.hurt(); if (g.state == 0) wake(g, e instanceof EntityDamageByEntityEvent b ? b.getDamager() instanceof Player p ? p : b.getDamager() instanceof Projectile s && s.getShooter() instanceof Player q ? q : null : null);
        getServer().getScheduler().runTask(this, () -> { if (!g.mob.isDead() && g.kind.equals("halfgone")) lose(g, stageFor(g.mob.getHealth())); });
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onBite(EntityDamageByEntityEvent e) { Gone g = herd.get(e.getDamager().getUniqueId()); if (g != null && g.body != null) g.body.punch(); }
    static int stageFor(double hp) { return hp <= 9.5 ? 3 : hp <= 15 ? 2 : hp <= 21 ? 1 : 0; }
    private void lose(Gone g, int to) {
        int was = g.body.stage(); if (to <= was) return;
        g.body.stage(to); Location at = g.mob.getLocation();
        at.getWorld().playSound(at, to == 3 ? Sound.BLOCK_BONE_BLOCK_BREAK : Sound.ENTITY_SKELETON_HURT, 1, to == 3 ? .7f : .9f);
        BlockData bone = Material.BONE_BLOCK.createBlockData(); at.getWorld().spawnParticle(Particle.BLOCK, at.clone().add(0, to == 3 ? .5 : 1.3, 0), 14, .2, .2, .2, bone);
        if (to == 3) { set(g.mob, Attribute.SCALE, .5); set(g.mob, Attribute.MOVEMENT_SPEED, .16); }     // low enough for a one-block gap
        for (UUID u : g.plain.keySet()) g.plain.put(u, 10);
    }
    @EventHandler(priority = EventPriority.MONITOR) public void onDeath(EntityDeathEvent e) {
        Gone g = herd.get(e.getEntity().getUniqueId()); if (g == null || e.isCancelled()) return;
        forget(g); if (g.body != null) { if (PLAIN.contains(g.kind)) g.body.topple(); else g.body.collapse(); heaps.add(g.body); }
        if (SPECIAL.contains(g.kind)) e.getEntity().getWorld().playSound(e.getEntity().getLocation(), Sound.BLOCK_BONE_BLOCK_BREAK, 1, .6f);
        for (UUID u : g.plain.keySet()) if (Bukkit.getPlayer(u) instanceof Player p) { g.flags = flags(g.mob); tell(g, p); }
    }
    /** setShouldBurnInDay(false) does not stop zombies burning here (0.4.2). Real fire, lava and flaming arrows still work. */
    @EventHandler(ignoreCancelled = true) public void onSun(EntityCombustEvent e) { if (!(e instanceof EntityCombustByBlockEvent) && !(e instanceof EntityCombustByEntityEvent) && herd.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true); }
    @EventHandler public void onTurn(EntityTransformEvent e) { if (herd.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true); }   // no turning into a drowned

    // ---- for operators
    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (c.getName().equals("zombies")) return ordinary(s, a);
        String kind = c.getName(), who = switch (kind) { case "halfgone" -> "Half Gone"; case "headinhand" -> "Head in Hand"; case "rooted" -> "The Rooted"; default -> "The Sleeper"; }; boolean buried = kind.equals("sleeper"); List<Gone> mine = herd.values().stream().filter(g -> g.kind.equals(kind)).toList();
        String w = a.length == 0 ? "come" : a[0]; int n = 1; try { if (a.length > 1) n = Integer.parseInt(a[1]); } catch (NumberFormatException x) { return false; }
        Player p = s instanceof Player q ? q : a.length > 2 ? Bukkit.getPlayerExact(a[2]) : null;
        switch (w) {
            case "come", "crowd" -> {
                if (p == null) { s.sendMessage("Say who for: " + kind + " crowd 1 NAME"); return true; }
                n = w.equals("come") ? 1 : Math.clamp(n, 1, 30); int made = 0; Location l = p.getLocation(); double yaw = Math.toRadians(l.getYaw());
                for (int i = 0; i < n && herd.size() < 40; i++) {
                    double turn = yaw + (n == 1 ? 0 : (i % 7 - 3) * .22), far = 7 + (n == 1 ? 0 : i / 7 * 1.5); Location at = l.clone().add(-Math.sin(turn) * far, 0, Math.cos(turn) * far); Location ok = ground(at, buried);
                    if (ok != null) { ok.setYaw(l.getYaw() + 180); ok.setPitch(0); if (make(kind, ok) != null) made++; }
                }
                s.sendMessage(made == 0 ? buried ? "He needs flat, solid ground, three blocks deep. Try somewhere else." : "No room for him here. Try somewhere more open." : made == 1 ? buried ? "The Sleeper is here. Look for the hand, then walk up to it." : kind.equals("rooted") ? "The Rooted is here. He won't move until you walk up to him." : who + " is here." : made + " of them are here.");
                if (made > 0 && p.getWorld().getDifficulty() == Difficulty.PEACEFUL) s.sendMessage("It is peaceful, so he can't hurt anyone.");
                else if (made > 0 && p.getGameMode() == GameMode.CREATIVE) s.sendMessage("He ignores you in creative. For a fight: /gamemode survival");
            }
            case "stage" -> { if (!kind.equals("halfgone")) { s.sendMessage("Only Half Gone falls apart."); return true; } int to = Math.clamp(n, 0, 3); mine.stream().filter(g -> g.body != null).min(Comparator.comparingDouble(g -> p == null || g.mob.getWorld() != p.getWorld() ? 0 : g.mob.getLocation().distanceSquared(p.getLocation()))).ifPresentOrElse(g -> { if (to <= g.body.stage()) s.sendMessage("Parts don't grow back."); else { g.mob.setHealth(to == 1 ? 21 : to == 2 ? 15 : 9); lose(g, to); s.sendMessage("Done."); } }, () -> s.sendMessage("He isn't here. Type /halfgone")); }
            case "stay", "walk" -> { boolean go = w.equals("walk"); mine.forEach(g -> { g.held = !go; if (g.state == 2) g.mob.setAware(go); }); s.sendMessage(go ? "Off they go." : "Standing still."); }
            case "remove" -> { for (Gone g : mine) { g.body.remove(); g.mob.remove(); forget(g); } s.sendMessage("Removed " + mine.size() + "."); }
            default -> { return false; }
        }
        return true;
    }
    /** The ordinary ones share one command: /zombies come overalls, /zombies crowd 10, /zombies show. */
    private boolean ordinary(CommandSender s, String[] a) {
        List<Gone> mine = herd.values().stream().filter(g -> PLAIN.contains(g.kind)).toList(); String w = a.length == 0 ? "come" : a[0].toLowerCase(Locale.ROOT); int n = 1; String kind = null; Player p = s instanceof Player q ? q : null;
        for (int i = 1; i < a.length; i++) {
            String x = a[i].toLowerCase(Locale.ROOT); if (x.matches("\\d{1,3}")) n = Integer.parseInt(x); else if (PLAIN.contains(x)) kind = x; else if (Bukkit.getPlayerExact(a[i]) instanceof Player q) p = q;
            else { s.sendMessage("I don't know " + a[i] + ". Try: " + String.join(", ", PLAIN)); return true; }
        }
        switch (w) {
            case "come", "crowd", "show" -> {
                if (p == null) { s.sendMessage("Say who for: zombies come NAME"); return true; }
                boolean show = w.equals("show"); n = w.equals("come") ? 1 : show ? PLAIN.size() : Math.clamp(n, 1, 30); int made = 0; String last = ""; Location l = p.getLocation(); double yaw = Math.toRadians(l.getYaw()), dx = -Math.sin(yaw), dz = Math.cos(yaw);
                for (int i = 0; i < n && herd.size() < 40; i++) {
                    double side = n == 1 ? 0 : show ? (3 - i) * 1.6 : (i % 7 - 3) * 1.5, far = 7 + (show ? 0 : i / 7 * 1.6); Location ok = ground(l.clone().add(dx * far - dz * side, 0, dz * far + dx * side), false); if (ok == null) continue;
                    String k = show ? PLAIN.get(i) : kind != null ? kind : PLAIN.get(random.nextInt(PLAIN.size())); ok.setYaw(l.getYaw() + 180); ok.setPitch(0); Gone g = make(k, ok); if (g == null) continue;
                    made++; last = k; if (show) { g.held = true; g.mob.setAware(false); }
                }
                s.sendMessage(made == 0 ? herd.size() >= 40 ? "There are 40 here already. Try /zombies remove first." : "No room here. Try somewhere more open." : made == 1 ? NAMES.get(last) + " is here." : show ? "Here they are. They'll stand still. /zombies walk lets them go." : made + " of them are here.");
                if (!show && made > 0) if (p.getWorld().getDifficulty() == Difficulty.PEACEFUL) s.sendMessage("It is peaceful, so they can't hurt anyone."); else if (p.getGameMode() == GameMode.CREATIVE) s.sendMessage("They ignore you in creative. For a fight: /gamemode survival");
            }
            case "stay", "walk" -> { boolean go = w.equals("walk"); mine.forEach(g -> { g.held = !go; g.mob.setAware(go); }); s.sendMessage(go ? "Off they go." : "Standing still."); }
            case "remove" -> { for (Gone g : mine) { g.body.remove(); g.mob.remove(); forget(g); } s.sendMessage("Removed " + mine.size() + "."); }
            case "pack" -> { reloadConfig(); checkPack(); s.sendMessage("Checking the Java pack address. The result goes to the server log."); }
            default -> { return false; }
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        boolean plain = c.getName().equals("zombies"); List<String> all = a.length == 1 ? plain ? List.of("come", "crowd", "show", "stay", "walk", "remove", "pack") : c.getName().equals("halfgone") ? List.of("come", "crowd", "stage", "stay", "walk", "remove") : List.of("come", "crowd", "stay", "walk", "remove") : plain && (a[0].equals("come") || a[0].equals("crowd")) ? PLAIN : List.of();
        return all.stream().filter(x -> x.startsWith(a[a.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
    /** Room to hide a whole zombie: solid ground all round, three blocks down, and nothing in the way above it. */
    private static boolean bed(Location q) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) { var b = q.getBlock().getRelative(x, 0, z); if (!b.isPassable() || b.isLiquid()) return false; for (int y = 1; y <= 3; y++) if (!b.getRelative(0, -y, 0).getType().isOccluding()) return false; }
        return true;
    }
    private static Location ground(Location at, boolean buried) {
        for (int d : new int[]{0, 1, -1, 2, -2, 3, -3}) { Location q = at.clone().add(0, d, 0); if (q.getBlock().isPassable() && !q.getBlock().isLiquid() && q.clone().add(0, 1, 0).getBlock().isPassable() && q.clone().add(0, -1, 0).getBlock().isSolid()) { q.setY(q.getBlockY()); if (!buried) return q; q.setX(q.getBlockX() + .5); q.setZ(q.getBlockZ() + .5); if (bed(q)) return q; } }
        return null;
    }
}
