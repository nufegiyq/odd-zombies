package odd;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.*;
import java.lang.Math;

/** What Java players see: small pieces riding one invisible anchor that follows the real, invisible zombie. */
public class Body {
    /** Every piece carries "<kind>_part", so leftovers can be found again. */
    private final String tag;
    /** Private tests only (-Doddzombies.trace=FILE): writes down every pose sent to players. */
    private static final java.io.PrintStream TRACE = open(System.getProperty("oddzombies.trace"));
    private static java.io.PrintStream open(String f) { try { return f == null ? null : new java.io.PrintStream(new java.io.FileOutputStream(f), true); } catch (java.io.IOException e) { return null; } }
    /** A piece lying on the ground until it is swept up. */
    private record Loose(ItemDisplay piece, Vector3f end, Quaternionf turn, int from) {}
    private final Rig rig; private final Zombie mob; private final ItemDisplay anchor; private final Interaction touch;
    private final Map<String, ItemDisplay> parts = new LinkedHashMap<>(); private final List<Loose> loose = new ArrayList<>();
    private final Set<UUID> viewers = new HashSet<>(); private final Plugin plugin; private final java.util.Random r = new java.util.Random();
    private Location last; private double stride = 90, speed, move, body, headYaw, headPitch, chase, swing = 1, crawl; private int age, stage, red; private boolean over, awake, falling; private double fall; private double rise = 1, vx, vz; private boolean walking; private Location shown; private final boolean buried;

    public Body(Plugin plugin, Zombie mob, Rig rig) {
        this.plugin = plugin; this.mob = mob; this.rig = rig; tag = rig.kind + "_part"; age = r.nextInt(400) * 2 + (mob.getEntityId() & 1);
        last = mob.getLocation(); body = last.getYaw(); Location at = flat(last); buried = rig.kind.equals("sleeper"); if (buried || rig.kind.equals("rooted")) rise = 0;
        shown = at.clone(); anchor = at.getWorld().spawn(at, ItemDisplay.class, d -> { base(d); d.setShadowRadius(buried ? 0 : small() ? .3f : .5f); d.setShadowStrength(1); });
        for (Rig.Bone b : rig.bones) if (b.solid() && rig.has(b.name(), 0)) add(b.name(), at);
        touch = at.getWorld().spawn(at, Interaction.class, i -> { i.setVisibleByDefault(false); i.setPersistent(false); i.setInteractionWidth(buried ? 1.5f : 1.1f); i.setInteractionHeight(.65f); i.setResponsive(true); i.addScoreboardTag(tag); });
        anchor.addPassenger(touch); pose(0);
    }
    private void add(String n, Location at) {
        ItemDisplay part = at.getWorld().spawn(at, ItemDisplay.class, d -> {
            base(d); d.setItemStack(item(n, false)); d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            if (n.equals("eye")) d.setBrightness(new Display.Brightness(15, 15));
        });
        parts.put(n, part); anchor.addPassenger(part);
        for (UUID u : viewers) if (Bukkit.getPlayer(u) instanceof Player p) p.showEntity(plugin, part);
    }
    private ItemStack item(String n, boolean red) {
        ItemStack i = new ItemStack(Material.PAPER);
        i.editMeta(m -> { m.setItemModel(new NamespacedKey("oddzombies", rig.kind + "_" + n + (awake && n.equals("head") ? "_awake" : ""))); if (red) { var c = m.getCustomModelDataComponent(); c.setColors(List.of(Color.fromRGB(255, 110, 100))); m.setCustomModelDataComponent(c); } });
        return i;
    }
    private void base(ItemDisplay d) { d.setVisibleByDefault(false); d.setPersistent(false); d.setTeleportDuration(2); d.setInterpolationDuration(2); d.setViewRange(.9f); d.addScoreboardTag(tag); }
    private boolean small() { return rig.walk > 300; }
    private static Location flat(Location l) { l = l.clone(); l.setYaw(0); l.setPitch(0); return l; }
    private static double wrap(double d) { return ((d % 360) + 540) % 360 - 180; }
    public boolean is(Entity e) { return e.equals(touch); }
    public int stage() { return stage; }
    public int pieces() { return parts.size(); }

    public void show(Player p) {
        if (!viewers.add(p.getUniqueId())) return;
        p.showEntity(plugin, anchor); parts.values().forEach(d -> p.showEntity(plugin, d)); loose.forEach(l -> p.showEntity(plugin, l.piece)); if (stage == 3 || buried && rise == 0) p.showEntity(plugin, touch);
    }
    public void hide(Player p) {
        if (!viewers.remove(p.getUniqueId())) return;
        p.hideEntity(plugin, touch); parts.values().forEach(d -> p.hideEntity(plugin, d)); loose.forEach(l -> p.hideEntity(plugin, l.piece)); p.hideEntity(plugin, anchor);
    }
    public void remove() { over = true; touch.remove(); parts.values().forEach(Entity::remove); loose.forEach(l -> l.piece.remove()); loose.clear(); parts.clear(); anchor.remove(); }

    /** Head in Hand's two faces. */
    public void wake(boolean on) { if (awake == on || over) return; awake = on; ItemDisplay d = parts.get("head"); if (d != null) d.setItemStack(item("head", red > 0)); }
    /** The Sleeper and the Rooted: how far they have got up. The loose earth, or the torn roots, stay behind. */
    public void rise(double to) {
        if (over || to == rise) return;
        if (rise == 0) { for (UUID u : viewers) if (Bukkit.getPlayer(u) instanceof Player p) p.hideEntity(plugin, touch); }
        rise = to; if (rise < 1) return;
        pose(2); anchor.setShadowRadius(.5f);
        for (String n : List.copyOf(parts.keySet())) if (n.startsWith("clod")) { ItemDisplay d = parts.remove(n); Transformation t = d.getTransformation(); anchor.removePassenger(d); loose.add(new Loose(d, t.getTranslation(), t.getLeftRotation(), age)); }
    }
    private static boolean plainPiece(String n) { return n.equals("eye") || n.startsWith("clod"); }
    public void punch() { swing = 0; }
    public void hurt() { if (red == 0) parts.forEach((n, d) -> { if (!plainPiece(n)) d.setItemStack(item(n, true)); }); red = 10; }
    /** Drops whatever the next stages take away. */
    public void stage(int to) {
        if (to <= stage || over) return;
        stage = to;
        for (String n : List.copyOf(parts.keySet())) if (!rig.has(n, stage)) drop(n);
        if (stage == 3) {
            Location at = flat(anchor.getLocation());
            for (Rig.Bone b : rig.bones) if (b.solid() && rig.has(b.name(), 3) && !parts.containsKey(b.name())) add(b.name(), at);
            anchor.setShadowRadius(.7f); viewers.forEach(u -> { if (Bukkit.getPlayer(u) instanceof Player p) p.showEntity(plugin, touch); });
        }
        pose(2);
    }
    /** He has no more fight in him: everything left falls in a heap. */
    public void collapse() {
        wake(false); over = true; touch.remove();
        for (String n : List.copyOf(parts.keySet())) if (n.equals("eye")) parts.remove(n).remove(); else drop(n);
    }
    /** An ordinary one topples over whole and is gone a second later. */
    public void topple() { hurt(); red = 100; over = falling = true; touch.remove(); }
    private void drop(String n) {
        sent.remove(n); ItemDisplay d = parts.remove(n); Transformation t = d.getTransformation(); if (red > 0) d.setItemStack(item(n, false));
        double a = r.nextDouble() * Math.PI * 2, far = .15 + r.nextDouble() * .4; Vector3f from = t.getTranslation();
        Vector3f end = new Vector3f((float) (from.x * 1.2 + Math.cos(a) * far), n.equals("head") ? .28f : n.equals("body") ? .15f : .09f, (float) (from.z * 1.2 + Math.sin(a) * far));
        Quaternionf turn = new Quaternionf().rotationY((float) (r.nextDouble() * Math.PI * 2)).rotateX((float) Math.toRadians(r.nextBoolean() ? 90 : -90));
        // first a small hop, then down
        Vector3f up = new Vector3f(from).lerp(end, .4f); up.y = from.y + .12f;
        anchor.removePassenger(d); move(d, up, new Quaternionf(t.getLeftRotation()).slerp(turn, .35f), 1, 3); loose.add(new Loose(d, end, turn, age));
    }
    private static void move(ItemDisplay d, Vector3f p, Quaternionf q, float size, int ticks) { d.setInterpolationDuration(ticks); d.setInterpolationDelay(0); d.setTransformation(new Transformation(p, q, new Vector3f(size), new Quaternionf())); }

    /** Returns false once he is gone and the last piece has been swept up. */
    public boolean tick(boolean alert) {
        age++;
        for (var it = loose.iterator(); it.hasNext(); ) {
            Loose l = it.next(); int old = age - l.from, stay = over ? 60 : 200;
            if (old == 3) move(l.piece, l.end, l.turn, 1, 5);
            else if (old == stay) move(l.piece, l.end, l.turn, .01f, 10);
            else if (old > stay + 10) { l.piece.remove(); it.remove(); }
        }
        if (falling) {
            if (parts.isEmpty()) return false;
            fall += .05; if (fall <= 1) pose(2);
            if (fall < 1.1) return true;
            shown.getWorld().spawnParticle(Particle.POOF, shown.clone().add(0, .3, 0), small() ? 10 : 20, .4, .2, .4, .02); remove(); return false;
        }
        if (over) { if (loose.isEmpty()) { anchor.remove(); return false; } return true; }
        if (red > 0 && --red == 0) parts.forEach((n, d) -> { if (!plainPiece(n)) d.setItemStack(item(n, false)); });
        Location now = mob.getLocation(); double dx = now.getX() - last.getX(), dz = now.getZ() - last.getZ();
        // Up against someone he shuffles a hair back and forth. Only movement that gets somewhere counts as walking, or his legs would tremble (0.3.3).
        vx += (dx - vx) * .3; vz += (dz - vz) * .3; speed = Math.hypot(vx, vz);
        walking = speed > (walking ? .018 : .03);
        move += ((walking ? Math.min(1, speed * 16) : 0) - move) * .35; if (move < .02) move = 0;
        stride += Math.min(speed * (stage == 3 ? Rig.CRAWL : rig.walk), 50) * (move > 0 ? 1 : 0);
        chase += ((alert ? 1 : 0) - chase) * .2; if (swing < 1) swing = Math.min(1, swing + .15);
        if (stage == 3 && crawl < 1) crawl = Math.min(1, crawl + .12);
        body = wrap(body + wrap(mob.getBodyYaw() - body) * .5);
        headYaw += (Math.clamp(wrap(now.getYaw() - body), -60, 60) - headYaw) * .4; headPitch += (Math.clamp(now.getPitch(), -40, 40) - headPitch) * .4;
        double ox = now.getX() - shown.getX(), oz = now.getZ() - shown.getZ(), off = Math.hypot(ox, oz); boolean moved = false;
        if (off > 2 || !now.getWorld().equals(shown.getWorld())) { shown = flat(now); moved = true; }
        else if (off > .001 && (walking || off > .15)) { shown.add(ox * .5, 0, oz * .5); moved = true; }
        if (now.getY() != shown.getY()) { shown.setY(now.getY()); moved = true; }
        if (moved) anchor.teleport(shown);
        last = now; if (TRACE != null) TRACE.println(Bukkit.getCurrentTick() + " anchor 2 " + shown.getX() + " " + shown.getY() + " " + shown.getZ() + " " + rise + " " + move + " " + stride + " " + speed);
        if (rise > 0 && rise < 1) { if (!viewers.isEmpty()) pose(3); return true; }      // the climb: a fresh pose every tick, each eased over three, so late messages don't show
        boolean busy = move > 0 || swing < 1 || (stage == 3 && crawl < 1);        // busy: a fresh pose every tick, eased over two. With one every second tick a late message froze his legs, then they jumped (0.3.4)
        if (!viewers.isEmpty() && (busy || age % 4 == 0)) pose(busy ? 2 : 4);
        return true;
    }
    /** The pose each piece was last given. A piece that has not moved must not be told again: the game restarts the slide on every message but only renews
     *  its start and end when the pose changed, so the same pose twice plays the last move over again. That was what made still legs jiggle (0.4.1). */
    private final Map<String, Rig.Pose> sent = new HashMap<>();
    private void pose(int ticks) {
        var p = rig.pose(new Rig.State(age / 20.0, stride, move, body, headYaw, headPitch, chase, swing, crawl, stage, rise, Math.min(1, fall)));
        for (var e : parts.entrySet()) { Rig.Pose q = p.get(e.getKey()); if (q.equals(sent.put(e.getKey(), q))) continue; move(e.getValue(), q.pos(), q.rot(), 1, ticks); if (TRACE != null) TRACE.println(Bukkit.getCurrentTick() + " " + e.getKey() + " " + ticks + " " + q.pos().x + " " + q.pos().y + " " + q.pos().z + " " + q.rot().x + " " + q.rot().y + " " + q.rot().z + " " + q.rot().w); }
    }
}
