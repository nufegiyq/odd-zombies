package odd;
import java.util.*;
import org.joml.*;
import java.lang.Math;

/** A skeleton: works out where each piece goes. Angles are written the way the model was drawn (front is -z) and turned round once. */
public class Rig {
    public record Bone(String name, String parent, Vector3f pivot, Vector3f rot, boolean solid) {}
    public record Pose(Vector3f pos, Quaternionf rot) {}
    /** move, chase and crawl run from 0 to 1; swing is how far through a punch he is, 0 to 1; rise is how far the Sleeper or the Rooted has got up; fall is toppling over at the end. */
    public record State(double t, double stride, double move, double bodyYaw, double headYaw, double headPitch, double chase, double swing, double crawl, int stage, double rise, double fall) {
        public State(double t, double stride, double move, double bodyYaw, double headYaw, double headPitch, double chase, double swing, double crawl, int stage) { this(t, stride, move, bodyYaw, headYaw, headPitch, chase, swing, crawl, stage, 1, 0); }
        public State(double t, double stride, double move, double bodyYaw, double headYaw, double headPitch, double chase, double swing, double crawl, int stage, double rise) { this(t, stride, move, bodyYaw, headYaw, headPitch, chase, swing, crawl, stage, rise, 0); }
    }
    /** Degrees of leg swing per block walked, and arm pull per block crawled. */
    public static final double CRAWL = 330; public final double walk;
    public final List<Bone> bones = new ArrayList<>(); private final Map<String, Bone> by = new HashMap<>();

    public final String kind; private final Look look;
    /** What makes one zombie different from the next: which pieces he has at each stage, and how he holds and moves them. */
    public interface Look { boolean has(String bone, int stage); double[] pose(String bone, State s); }
    /** Each line of rig.txt starts with the kind of zombie the bone belongs to. */
    public Rig(String kind, List<String> lines) {
        this.kind = kind; look = switch (kind) { case "halfgone" -> new Gone(); case "headinhand" -> new Head(); case "rooted" -> new Rooted(lines); case "sleeper" -> new Sleeper(lines); default -> new Plain(kind, lines); }; walk = look instanceof Plain q && q.baby ? 480 : 256;
        for (String l : lines) {
            if (!l.startsWith(kind + " ")) continue;
            String[] a = l.trim().substring(kind.length() + 1).split(" ");
            float[] f = new float[7]; for (int i = 0; i < 7; i++) f[i] = Float.parseFloat(a[i + 2]);
            Bone b = new Bone(a[0], a[1], new Vector3f(f[0], f[1], f[2]), new Vector3f(f[3], f[4], f[5]), f[6] > 0); bones.add(b); by.put(b.name, b);
        }
    }
    private static double sin(double d) { return Math.sin(Math.toRadians(d)); }
    private static double cos(double d) { return Math.cos(Math.toRadians(d)); }
    private static double[] v(double... q) { return Arrays.copyOf(q, 6); }

    public Map<String, Pose> pose(State s) {
        Map<String, Pose> out = new LinkedHashMap<>();
        for (Bone b : bones) {
            double[] a = look.pose(b.name, s);
            // turn round to face +z: x and z change sign, angles about them too
            Quaternionf q = new Quaternionf().rotationZYX((float) -Math.toRadians(b.rot.z + a[2]), (float) Math.toRadians(b.rot.y + a[1]), (float) -Math.toRadians(b.rot.x + a[0]));
            Vector3f off = new Vector3f(b.pivot); Pose p = out.get(b.parent);
            if (p != null) off.sub(by.get(b.parent).pivot);
            off.add((float) a[3], (float) a[4], (float) a[5]).mul(-1 / 16f, 1 / 16f, -1 / 16f);
            if (p == null && s.fall > 0) { double k = s.fall * s.fall; q.rotateZ((float) Math.toRadians(88 * k)); off.y += (float) (k * (walk > 300 ? .15 : .28)); }
            out.put(b.name, p == null ? new Pose(off, q) : new Pose(p.rot.transform(off).add(p.pos), new Quaternionf(p.rot).mul(q)));
        }
        return out;
    }
    public boolean has(String n, int stage) { return look.has(n, stage); }

    /** The ordinary ones, big and small: they walk, look and grab like any zombie. How each one holds himself is in models/styles.json. */
    private static final class Plain implements Look {
        private final double[] q; final boolean baby;
        Plain(String kind, List<String> lines) {
            q = lines.stream().filter(l -> l.startsWith(kind + "-style ")).findFirst().map(l -> Arrays.stream(l.split(" ")).skip(1).mapToDouble(Double::parseDouble).toArray()).orElseThrow(() -> new IllegalStateException("No style for " + kind));
            baby = q[12] > 0;
        }
        @Override public boolean has(String n, int stage) { return true; }
        @Override public double[] pose(String n, State s) {
            double t = s.t, m = s.move, c = cos(s.stride) * m, w = sin(s.stride), up = s.chase, hit = sin(s.swing * 180), k = baby ? .5 : 1;
            return switch (n) {
                case "root" -> v(0, -s.bodyYaw, 0);
                case "body" -> v(q[0] - up * 3 + sin(t * 60) * 1.5, q[1] + c * 3, q[2] + cos(s.stride + 90) * m * 2, 0, Math.abs(w) * .4 * k * m, 0);
                case "head" -> v(q[3] - Math.max(s.headPitch * .6, s.headPitch * .4), -s.headYaw, q[4] + sin(t * 47) * 2, 0, k, -1.2 * k);
                case "jaw" -> v(-1 - Math.abs(sin(t * 110)) * 2.5);
                case "arm_r" -> v((14 + c * 14) * (1 - up) + q[5] * up + sin(t * 85) * 4 - hit * 50, 0, q[6]);
                case "arm_l" -> v((14 - c * 14) * (1 - up) + q[7] * up - sin(t * 85) * 4 - hit * 50, 0, q[8]);
                case "fore_r" -> v(q[9]);
                case "fore_l" -> v(q[10]);
                case "leg_l" -> v(2 + c * q[11], 0, 0, 0, Math.max(0, -w) * k * m, 0);
                case "leg_r" -> v(-2 - c * q[11], 0, 0, 0, Math.max(0, w) * k * m, 0);
                case "shin_l" -> v(-3 - Math.max(0, -w) * 16 * m);
                case "shin_r" -> v(-3 - Math.max(0, w) * 16 * m);
                default -> v();
            };
        }
    }

    /** Half gone: falls apart, then crawls. */
    private static final class Gone implements Look {
        @Override public boolean has(String n, int stage) {
            return switch (n) {
                case "jaw" -> stage < 1;
                case "arm_r", "fore_r", "hand_r" -> stage < 2;
                case "hips", "leg_l", "leg_r", "shin_r", "foot_r" -> stage < 3;
                case "tail", "tail2" -> stage >= 3;
                default -> true;
            };
        }
        @Override public double[] pose(String n, State s) {
            double[] a = stand(n, s); double k = s.crawl * s.crawl * (3 - 2 * s.crawl);
            if (k > 0) { double[] c = crawl(n, s); for (int i = 0; i < 6; i++) a[i] += (c[i] - a[i]) * k; }
            return a;
        }
        private static double[] stand(String n, State s) {
            double t = s.t, m = s.move, c = cos(s.stride) * m, hit = sin(s.swing * 180);
            return switch (n) {
                case "root" -> v(0, -s.bodyYaw, 0);
                case "body" -> v(-24 + sin(t * 70) * 1.5, 8 + c * 5, (s.stage >= 2 ? 6 : -10) + cos(s.stride + 90) * m * 4, 0, Math.abs(sin(s.stride)) * .6 * m, 0);
                case "head" -> v(14 - s.headPitch, -s.headYaw, -8 + sin(t * 43) * 4);
                case "jaw" -> v(-1.5 - Math.abs(sin(t * 130)) * 5, 0, 1);
                case "arm_l" -> v(34 + 56 * s.chase + sin(t * 85) * 4 - hit * 55, -8, -4);
                case "arm_r" -> v(30 + c * 12, 0, 2);
                case "sleeve" -> s.stage >= 2 ? v(4, 0, 4) : v(30 + c * 12, 0, 2);
                case "fore_r" -> v(14 + sin(t * 85 + 40) * 4);
                case "hand_r" -> v(16 + sin(t * 85 + 90) * 7);
                case "leg_l" -> v(3 + c * 28, 0, 0, 0, Math.max(0, -sin(s.stride)) * 1.4 * m, 0);
                case "leg_r" -> v(-6 - 5 * m - c * 17, -14, 0);          // the bony one drags
                case "shin_r" -> v(-4 - 10 * m);
                case "foot_r" -> v(10 + 16 * m, -24, 0);
                default -> v();
            };
        }
        private static double[] crawl(String n, State s) {
            double t = s.t, p = cos(s.stride) * s.move, hit = sin(s.swing * 180);
            return switch (n) {
                case "root" -> v(0, -s.bodyYaw, 0, 0, -10.8, 0);
                case "body" -> v(-68 + sin(t * 70) * 1.5, 4 + p * 7, p * 4, 0, 0, 6 + p * 1.6);
                case "head" -> v(62 - s.headPitch, -s.headYaw * .6, -6 + sin(t * 43) * 4);
                case "arm_l" -> v(140 + p * 20 - hit * 30, -6, -6);
                case "tail" -> v(-4, 0, 10 - p * 12);
                case "tail2" -> v(-6, 0, 22 - p * 16);
                default -> v();
            };
        }
    }

    /** Waits in one pose, then goes through a few more to his feet and is up for good. */
    private static abstract class Riser implements Look {
        private final double[][] win = new double[5][];                        // when he moves on to each pose, from sleeper.py; they overlap, so he never stops dead
        private final List<Map<String, double[]>> keys = new ArrayList<>();
        Riser(String kind, List<String> lines) {
            for (int i = 0; i < win.length - 1; i++) keys.add(new HashMap<>());
            for (String l : lines) if (l.startsWith(kind + "-win ")) { String[] a = l.split(" "); win[Integer.parseInt(a[1])] = new double[]{Double.parseDouble(a[2]), Double.parseDouble(a[3])}; }
            for (String l : lines) if (l.startsWith(kind + "-key ")) { String[] a = l.split(" "); double[] v = new double[6]; for (int i = 0; i < 6; i++) v[i] = Double.parseDouble(a[i + 3]); keys.get(Integer.parseInt(a[1])).put(a[2], v); }
        }
        @Override public boolean has(String n, int stage) { return true; }
        abstract double[] stand(String n, State s);
        /** What he does while he waits, and what the loose bits on the ground do. */
        abstract void wait(String n, State s, double[] a);
        abstract double clod(String n, State s);
        double step(double r, int i) { double q = Math.clamp((r - win[i][0]) / (win[i][1] - win[i][0]), 0, 1); return q * q * (3 - 2 * q); }
        @Override public double[] pose(String n, State s) {
            if (n.startsWith("clod")) return v(0, -s.bodyYaw, 0, 0, clod(n, s), 0);
            double[] a = keys.get(0).getOrDefault(n, new double[6]).clone(), was = a.clone(), up = stand(n, s);
            for (int i = 1; i < win.length; i++) {
                double[] to = i < keys.size() ? keys.get(i).getOrDefault(n, new double[6]) : up; double k = step(s.rise, i);
                for (int j = 0; j < 6; j++) a[j] += (to[j] - was[j]) * k;
                was = to;
            }
            if (n.equals("root")) { a[1] = -s.bodyYaw; double x = a[3], z = a[5], c = cos(s.bodyYaw), d = sin(s.bodyYaw); a[3] = x * c - z * d; a[5] = x * d + z * c; }     // the shift turns with him (0.3.2: it did not, so facing you his foot shot out and slid back)
            wait(n, s, a); return a;
        }
    }
    /** The Sleeper: only a hand shows until someone comes close, then he climbs out. */
    private static final class Sleeper extends Riser {
        Sleeper(List<String> lines) { super("sleeper", lines); }
        @Override double clod(String n, State s) { return n.charAt(4) > '3' ? -4 + 4 * step(s.rise, 1) : 0; }                        // clod4-6 are thrown up as he climbs
        @Override void wait(String n, State s, double[] a) { if (n.equals("fore_r") && s.rise == 0) a[0] += Math.pow(Math.max(0, sin(s.t * 60)), 14) * sin(s.t * 1300) * 9; }      // a twitch every six seconds
        @Override double[] stand(String n, State s) {
            double t = s.t, m = s.move, c = cos(s.stride) * m, up = s.chase, hit = sin(s.swing * 180);
            return switch (n) {
                case "body" -> v(-8 - up * 3 + sin(t * 60) * 1.5, c * 3, cos(s.stride + 90) * m * 2, 0, Math.abs(sin(s.stride)) * .4 * m, 0);
                case "head" -> v(4 - Math.max(s.headPitch * .6, s.headPitch * .4), -s.headYaw, -3 + sin(t * 47) * 2, 0, 1, -1.2);
                case "jaw" -> v(-1 - Math.abs(sin(t * 110)) * 2.5);
                case "arm_r" -> v(14 + c * 14 + (68 - c * 14) * up + sin(t * 85) * 4 - hit * 50, 0, 4);
                case "arm_l" -> v(14 - c * 14 + (60 + c * 14) * up - sin(t * 85) * 4 - hit * 50, 0, -4);
                case "fore_r" -> v(8);
                case "fore_l" -> v(12);
                case "leg_l" -> v(2 + c * 28, 0, 0, 0, Math.max(0, -sin(s.stride)) * m, 0);
                case "leg_r" -> v(-2 - c * 28, 0, 0, 0, Math.max(0, sin(s.stride)) * m, 0);
                case "shin_l" -> v(-3 - Math.max(0, -sin(s.stride)) * 16 * m);
                case "shin_r" -> v(-3 - Math.max(0, sin(s.stride)) * 16 * m);
                default -> v();
            };
        }
    }

    /** The Rooted: stands like a dead tree until someone comes close, then tears his feet out of the ground. One leg is mostly root and stays stiff. */
    private static final class Rooted extends Riser {
        Rooted(List<String> lines) { super("rooted", lines); }
        @Override double clod(String n, State s) { return 0; }
        @Override void wait(String n, State s, double[] a) { if (n.equals("body")) a[2] += sin(s.t * 28) * .8 * (1 - step(s.rise, 1)); }       // he sways a little, like a tree
        @Override double[] stand(String n, State s) {
            double t = s.t, m = s.move, c = cos(s.stride) * m, up = s.chase, hit = sin(s.swing * 180);
            return switch (n) {
                case "body" -> v(-10 - up * 4 + sin(t * 45) * 1.5, -4 + c * 3, 7 + cos(s.stride + 90) * m * 4, 0, Math.abs(sin(s.stride)) * .4 * m, 0);
                case "head" -> v(6 - Math.max(s.headPitch * .6, s.headPitch * .4), -s.headYaw, -9 + sin(t * 37) * 2, 0, 1, -1.2);
                case "jaw" -> v(-1 - Math.abs(sin(t * 90)) * 2.5);
                case "arm_r" -> v(26 + c * 8 + (36 - c * 8) * up + sin(t * 60) * 3 - hit * 50, 0, 28 - 10 * up);
                case "arm_l" -> v(16 - c * 14 + (58 + c * 14) * up - sin(t * 70) * 4 - hit * 50, 0, -5);
                case "fore_r" -> v(16, 0, 6);
                case "fore_l" -> v(14);
                case "leg_l" -> v(2 + c * 26, 0, 0, 0, Math.max(0, -sin(s.stride)) * m, 0);
                case "leg_r" -> v(-3 - c * 17, -6, 0, 0, Math.max(0, sin(s.stride)) * .8 * m, 0);
                case "shin_l" -> v(-3 - Math.max(0, -sin(s.stride)) * 16 * m);
                case "shin_r" -> v(-2 - Math.max(0, sin(s.stride)) * 4 * m);
                default -> v();
            };
        }
    }

    /** Head in Hand: carries his head on his left arm. It nods in its sleep until he notices someone, then it looks at them. */
    private static final class Head implements Look {
        @Override public boolean has(String n, int stage) { return true; }
        @Override public double[] pose(String n, State s) {
            double t = s.t, m = s.move, c = cos(s.stride) * m, up = s.chase, hit = sin(s.swing * 180);
            return switch (n) {
                case "root" -> v(0, -s.bodyYaw, 0);
                case "body" -> v(-7 - up * 4 + sin(t * 65) * 1.5, -2 + c * 3, 2 + cos(s.stride + 90) * m * 2, 0, Math.abs(sin(s.stride)) * .4 * m, 0);
                case "head" -> v(mix(-10 - sin(t * 55) * 4, -Math.clamp(s.headPitch, -20, 20), up), -Math.clamp(s.headYaw, -30, 30) * up, mix(sin(t * 38) * 6, sin(t * 50) * 3, up),
                    0, 0, -Math.abs(Math.clamp(s.headYaw, -30, 30)) * .07 * up);          // held further out as it turns, clear of his chest
                case "arm_l" -> v(6, 0, -6);
                case "fore_l" -> v(84, 18, 0);
                case "arm_r" -> v(mix(14 + c * 14, 72, up) + sin(t * 85) * 4 - hit * 50, 0, mix(4, 8, up));
                case "fore_r" -> v(12 + sin(t * 85 + 40) * 4);
                case "leg_l" -> v(2 + c * 28, 0, 0, 0, Math.max(0, -sin(s.stride)) * m, 0);
                case "leg_r" -> v(-2 - c * 28, 0, 0, 0, Math.max(0, sin(s.stride)) * m, 0);
                case "shin_l" -> v(-3 - Math.max(0, -sin(s.stride)) * 16 * m);
                case "shin_r" -> v(-3 - Math.max(0, sin(s.stride)) * 16 * m);
                default -> v();
            };
        }
        private static double mix(double a, double b, double k) { return a + (b - a) * k; }
    }
}
