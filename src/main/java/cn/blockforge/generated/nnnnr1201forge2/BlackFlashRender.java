package cn.blockforge.generated.nnnnr1201forge2;

import java.io.File;
import java.util.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 黑闪表现层（客户端，kind=85，全项目调用最多的黑闪通道 · 共 9 处服务端调用）。
 *
 * <p>纯顶点通路自绘（普通 Alpha 混合，能绘出真正纯黑芯）+ 短寿命 Photon 辅光（复用既有贴图，零新增贴图）：</p>
 * <ul>
 *   <li><b>贯穿空气的黑色闪电</b>：10 道锐利主贯穿巨雷（长 20–30 格、14–18 段急折、每道 1–2 条尖锐分叉枝雷，前 2.2 刻高速劈开延伸）
 *       + 16 道中距爆裂细电弧（长 9–15 格）；三层配色＝暗红微晕 + 猩红锐边 + 极纯黑芯（头锐尾针，起手 1.8 刻叠极细白红闪芯），
 *       配合中心空间扭曲黑核与 72 颗高速拉丝黑红电火花。</li>
 *   <li><b>超级力量感拳风</b>：与黑电同刻同步爆发——双层音爆马赫锥（带高亮压缩前缘与锥面高速气流线）
 *       + 6 层 24 段高对比白银/淡青/微红拳风冲击环 + 48 道高速气浪风压流线 + 水平径向 9 格扩散气浪
 *       （无方向参数时自动切换全向强拳风，绝不空拳风）。</li>
 *   <li><b>干净消散</b>：{@link #tick()} 自动按寿命清理过期实例并在切换维度时清空，Photon 辅光寿命 ≤9 刻自动回收。</li>
 * </ul>
 */
public final class BlackFlashRender {
    private record Bolt(Vec3[] pts, List<Vec3[]> branches, double width, double phase, boolean main) {}
    private record Spark(Vec3 dir, double speed, double size, double phase) {}
    private record WindStreak(Vec3 dir, double speed, double length, double width, boolean radial) {}

    private static final class Flash {
        final Vec3 pos, dir;
        final long born;
        final List<Bolt> bolts = new ArrayList<>();
        final List<Spark> sparks = new ArrayList<>();
        final List<WindStreak> windStreaks = new ArrayList<>();

        Flash(Vec3 pos, Vec3 dir, long born, Random rnd) {
            this.pos = pos;
            this.dir = dir;
            this.born = born;
            boolean hasDir = dir.lengthSqr() > 1e-6;
            Vec3 axis = hasDir ? dir : FALLBACK;
            Vec3[] basis = ortho(axis);
            Vec3 e1 = basis[0], e2 = basis[1];

            // 1. 主贯穿巨雷（10 道，长 20–30 格，锐利纤细、头粗尾针、带分叉枝雷）
            for (int i = 0; i < MAIN_BOLTS; i++) {
                Vec3 baseDir;
                double totalLen;
                if (hasDir && i < 4) {
                    // 4 道沿出拳方向贯穿前方空气
                    double a = i * (Math.PI * 0.5) + rnd.nextDouble() * 0.6;
                    double spread = 0.06 + rnd.nextDouble() * 0.28;
                    baseDir = axis.add(e1.scale(Math.cos(a) * spread)).add(e2.scale(Math.sin(a) * spread)).normalize();
                    totalLen = 22.0 + rnd.nextDouble() * 8.0;
                } else if (hasDir && i < 6) {
                    // 2 道反向撕裂出拳后方空气
                    double a = rnd.nextDouble() * Math.PI * 2;
                    double spread = 0.08 + rnd.nextDouble() * 0.34;
                    baseDir = axis.scale(-1).add(e1.scale(Math.cos(a) * spread)).add(e2.scale(Math.sin(a) * spread)).normalize();
                    totalLen = 18.0 + rnd.nextDouble() * 6.0;
                } else {
                    // 4 道（或无方向时全部 10 道）大跨度斜劈贯穿四周空间
                    baseDir = randomUnit(rnd);
                    totalLen = 20.0 + rnd.nextDouble() * 8.0;
                }
                int seg = MAIN_SEG_MIN + rnd.nextInt(MAIN_SEG_MAX - MAIN_SEG_MIN + 1);
                Vec3[] pts = buildPolyline(baseDir, totalLen, seg, 0.44, rnd);
                List<Vec3[]> branches = new ArrayList<>();
                int branchCount = 1 + rnd.nextInt(2);
                for (int b = 0; b < branchCount; b++) {
                    int idx = 3 + rnd.nextInt(Math.max(1, seg - 6));
                    Vec3 bDir = baseDir.add(randomUnit(rnd).scale(0.85)).normalize();
                    Vec3[] raw = buildPolyline(bDir, 5.5 + rnd.nextDouble() * 4.5, 6 + rnd.nextInt(3), 0.52, rnd);
                    Vec3 anchor = pts[idx];
                    for (int k = 0; k < raw.length; k++) raw[k] = raw[k].add(anchor);
                    branches.add(raw);
                }
                bolts.add(new Bolt(pts, branches, 0.085 + rnd.nextDouble() * 0.05, rnd.nextDouble() * 6.28, true));
            }

            // 2. 中距爆裂细电弧（16 道，长 9–15 格）
            for (int i = 0; i < BURST_BOLTS; i++) {
                Vec3 baseDir = randomUnit(rnd);
                int seg = BURST_SEG_MIN + rnd.nextInt(BURST_SEG_MAX - BURST_SEG_MIN + 1);
                Vec3[] pts = buildPolyline(baseDir, 9.0 + rnd.nextDouble() * 6.0, seg, 0.54, rnd);
                bolts.add(new Bolt(pts, List.of(), 0.048 + rnd.nextDouble() * 0.038, rnd.nextDouble() * 6.28, false));
            }

            // 3. 高速拉丝黑红火星（72 颗）
            for (int i = 0; i < SPARKS; i++) {
                Vec3 sDir;
                if (hasDir && i < 30) {
                    double a = rnd.nextDouble() * Math.PI * 2;
                    double sp = 0.12 + rnd.nextDouble() * 0.68;
                    sDir = axis.add(e1.scale(Math.cos(a) * sp)).add(e2.scale(Math.sin(a) * sp)).normalize();
                } else {
                    sDir = randomUnit(rnd);
                }
                sparks.add(new Spark(sDir, 1.5 + rnd.nextDouble() * 3.2, 0.038 + rnd.nextDouble() * 0.052, rnd.nextDouble() * 6.28));
            }

            // 4. 拳风高速气浪线条（48 道：30 道前向圆锥 + 18 道四周径向）
            for (int i = 0; i < WIND_STREAKS; i++) {
                boolean radial = !hasDir || i >= 30;
                Vec3 wDir;
                if (!radial) {
                    double a = (i / 30.0) * Math.PI * 2 + (rnd.nextDouble() - 0.5) * 0.22;
                    double cone = 0.16 + rnd.nextDouble() * 0.56;
                    wDir = axis.add(e1.scale(Math.cos(a) * cone)).add(e2.scale(Math.sin(a) * cone)).normalize();
                    windStreaks.add(new WindStreak(wDir, 1.15 + rnd.nextDouble() * 0.80, 2.8 + rnd.nextDouble() * 2.6, 0.095 + rnd.nextDouble() * 0.09, false));
                } else {
                    double a = rnd.nextDouble() * Math.PI * 2;
                    double elev = (rnd.nextDouble() - 0.5) * 0.50;
                    wDir = hasDir
                        ? e1.scale(Math.cos(a)).add(e2.scale(Math.sin(a))).add(axis.scale(elev)).normalize()
                        : new Vec3(Math.cos(a), elev, Math.sin(a)).normalize();
                    windStreaks.add(new WindStreak(wDir, 0.80 + rnd.nextDouble() * 0.60, 2.0 + rnd.nextDouble() * 1.8, 0.08 + rnd.nextDouble() * 0.075, true));
                }
            }
        }
    }

    private static final List<Flash> FLASHES = new ArrayList<>();
    private static final Random RND = new Random();
    private static Level lastLevel;

    private static final int MAIN_BOLTS = 10, BURST_BOLTS = 16;
    private static final int MAIN_SEG_MIN = 14, MAIN_SEG_MAX = 18;
    private static final int BURST_SEG_MIN = 10, BURST_SEG_MAX = 13;
    private static final int SPARKS = 72, CORE_SPARKS = 14, WIND_STREAKS = 48;
    private static final int LIFE = 16, WIND_LIFE = 12;

    private static final int DARK_RED = 0xFF9C0A14, RED = 0xFFFF2018, BLACK = 0xFF040406, FLASH_CORE = 0xFFFFEAE4;
    private static final int WIND_WHITE = 0xFFFFFFFF, WIND_SILVER = 0xFFEBF4FF, WIND_CYAN = 0xFFC8E8FF, WIND_TINT = 0xFFFFD4D6;
    private static final int BLOOM_RED = 0xFF8A1208;
    private static final String GLOW = "textures/effect/glow.png";
    private static final Vec3 FALLBACK = new Vec3(0, 0, 1);

    // 仅在存在 run-client/.bf_selftest 标记文件时触发实机自检，正常游玩零开销
    private static Boolean selfTestEnabled;
    private static int stTick;
    private static long stLastBorn = -1;
    private static int stStage;
    private static Vec3 stPos, stDir;

    public static void play(Vec3 pos, Vec3 dir) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 d = dir == null || dir.lengthSqr() < 1e-6 ? Vec3.ZERO : dir.normalize();
        FLASHES.add(new Flash(pos, d, mc.level.getGameTime(), RND));
        if (FLASHES.size() > 14) FLASHES.remove(0);
        try {
            PhotonFx.spark(pos, 0.9, 0.65, 0xFFFF2414, BLOOM_RED, GLOW, true, 1, 7, 28, 0.45);
            PhotonFx.spark(pos, 1.3, 1.05, 0xFFFFFFFF, 0xFFFFFFFF, GLOW, true, 1, 5, 14, 0.25);
            PhotonFx.ray(pos, 2.0, 0.06, 1.8, 0xDDEEF6FF, 0xFF88A8CC, true, 2, 7, 26, 1.5);
            PhotonFx.ring(pos, 3.8, 1.0, 0xFFFFFFFF, 0xFFFFFFFF, 20, 2, 8);
            if (d.lengthSqr() > 1e-6) {
                PhotonFx.ring(pos.add(d.scale(2.8)), 3.4, 0.85, 0xFFE6F2FF, BLOOM_RED, 22, 2, 9);
            }
        } catch (Throwable ignored) {}
        Client.shake(24);
    }

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            if (!FLASHES.isEmpty()) FLASHES.clear();
            lastLevel = null;
            return;
        }
        if (lastLevel != mc.level) {
            if (lastLevel != null) FLASHES.clear();
            lastLevel = mc.level;
        }
        long now = mc.level.getGameTime();
        FLASHES.removeIf(f -> now - f.born > LIFE + 1 || now < f.born - 5);

        if (selfTestEnabled == null) {
            selfTestEnabled = new File(mc.gameDirectory, ".bf_selftest").exists();
        }
        if (Boolean.TRUE.equals(selfTestEnabled) && stStage < 10) {
            runSelfTest(mc, now);
        }
    }

    public static void clear() {
        FLASHES.clear();
    }

    public static void draw(BufferBuilder b, PoseStack ps, Vec3 cam, float partial) {
        if (FLASHES.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long gameTime = mc.level.getGameTime();
        for (Flash f : FLASHES) {
            double age = gameTime - f.born + partial;
            if (age < 0 || age > LIFE) continue;
            double life = Math.max(0, 1.0 - age / LIFE);

            // ---- 1. 中距爆裂细电弧（底层背景电网） ----
            double burstReach = Math.min(1.0, (age + 0.35) / 1.8);
            double flashCoreAlpha = age < 1.8 ? (1.0 - age / 1.8) : 0.0;
            for (Bolt bolt : f.bolts) {
                if (!bolt.main()) {
                    drawPolyline(b, ps, f.pos, bolt.pts(), bolt.width(), bolt.phase(), burstReach, age, life, flashCoreAlpha * 0.7, cam);
                }
            }

            // ---- 2. 超级力量感拳风（马赫锥 + 6 层高对比冲击环 + 48 道高速气流线 + 水平冲击波） ----
            if (age <= WIND_LIFE) {
                drawFistWind(b, ps, f, age, cam);
            }

            // ---- 3. 空间扭曲中心黑核（起手 3.5 刻极速膨胀坍缩） ----
            if (age <= 3.6) {
                drawDistortionCore(b, ps, f.pos, age, cam);
            }

            // ---- 4. 主贯穿黑色巨雷（最顶层，锐利纯黑闪电直接劈穿马赫锥与大片天空！） ----
            double mainReach = Math.min(1.0, (age + 0.45) / 2.2);
            for (Bolt bolt : f.bolts) {
                if (!bolt.main()) continue;
                drawPolyline(b, ps, f.pos, bolt.pts(), bolt.width(), bolt.phase(), mainReach, age, life, flashCoreAlpha, cam);
                if (!bolt.branches().isEmpty() && mainReach > 0.32) {
                    double branchReach = Math.min(1.0, (mainReach - 0.32) / 0.55);
                    for (Vec3[] br : bolt.branches()) {
                        drawPolyline(b, ps, f.pos, br, bolt.width() * 0.58, bolt.phase() + 1.9, branchReach, age, life * 0.92, flashCoreAlpha * 0.65, cam);
                    }
                }
            }

            // ---- 5. 高速拉丝黑红火星 ----
            for (Spark s : f.sparks) {
                double wave = Math.sin(age * 2.2 + s.phase());
                if (wave < -0.35 && age > 2.0) continue;
                double dist = s.speed() * (age * 0.88 + 0.3);
                Vec3 head = f.pos.add(s.dir().scale(dist));
                double streakLen = Math.min(2.4, s.speed() * 0.42 + s.size() * 4.5);
                Vec3 tail = head.subtract(s.dir().scale(streakLen));
                int a = (int) ((0.38 + 0.62 * Math.abs(wave)) * life * 255);
                double w = s.size() * (0.85 + 0.25 * life);
                ribbon(b, ps, tail, head, w * 1.9 + 0.012, ((int) (a * 0.52) << 24) | (RED & 0xFFFFFF), cam);
                ribbon(b, ps, tail, head, w, (a << 24) | (BLACK & 0xFFFFFF), cam);
            }

            // ---- 6. 贴核狂躁电火花 ----
            for (int i = 0; i < CORE_SPARKS; i++) {
                double ang = i * Math.PI * 2 / CORE_SPARKS + age * 0.35;
                double rad = 0.45 + age * 0.14;
                Vec3 p = f.pos.add(Math.cos(ang) * rad, 0.30 * Math.sin(ang * 2.0 + age * 1.3), Math.sin(ang) * rad);
                sparkQuad(b, ps, p, 0.12 * (0.65 + 0.35 * life), life, age, i * 1.15, cam);
            }
        }
    }

    // ---------------------------------------------------------------- 拳风绘制
    private static void drawFistWind(BufferBuilder b, PoseStack ps, Flash f, double age, Vec3 cam) {
        double wt = age / WIND_LIFE;
        double wl = Math.max(0.0, 1.0 - wt);
        double exp = 1.0 - (1.0 - wt) * (1.0 - wt);
        // 前半程维持高可见度，后半程干脆收尾
        double punchFade = Math.pow(wl, 1.35);
        boolean hasDir = f.dir.lengthSqr() > 1e-6;

        if (hasDir) {
            Vec3 d = f.dir;
            // ① 双层音爆马赫锥（带清晰高亮压缩前缘 + 锥面气流棱线）
            Vec3 outerApex = f.pos.add(d.scale(-0.5 + exp * 2.6));
            double outerLen = 10.5 * (0.40 + 0.60 * exp);
            double outerRad = 5.6 * (0.35 + 0.65 * exp);
            machCone(b, ps, outerApex, d, outerLen, outerRad, (int) (185 * punchFade), (int) (16 * punchFade), WIND_SILVER);

            Vec3 innerApex = f.pos.add(d.scale(-0.1 + exp * 3.4));
            double innerLen = 7.2 * (0.42 + 0.58 * exp);
            double innerRad = 3.0 * (0.35 + 0.65 * exp);
            machCone(b, ps, innerApex, d, innerLen, innerRad, (int) (210 * punchFade), (int) (22 * punchFade), WIND_CYAN);

            // ② 6 层加速推进的高对比拳风冲击环（白银亮芯 + 淡青/微红气浪外沿）
            doubleRing(b, ps, f.pos.add(d.scale(0.8 + exp * 11.2)), d, 3.6 * (0.35 + 0.85 * exp), 0.52 * (0.6 + 0.4 * wl),
                WIND_WHITE, WIND_CYAN, punchFade, cam);
            doubleRing(b, ps, f.pos.add(d.scale(0.5 + exp * 8.2)), d, 5.2 * (0.35 + 0.85 * exp), 0.46 * (0.6 + 0.4 * wl),
                WIND_WHITE, WIND_TINT, punchFade * 0.92, cam);
            doubleRing(b, ps, f.pos.add(d.scale(0.3 + exp * 5.6)), d, 6.6 * (0.32 + 0.85 * exp), 0.42 * (0.6 + 0.4 * wl),
                WIND_SILVER, WIND_CYAN, punchFade * 0.86, cam);
            doubleRing(b, ps, f.pos.add(d.scale(0.1 + exp * 3.4)), d, 7.8 * (0.30 + 0.82 * exp), 0.34 * (0.6 + 0.4 * wl),
                WIND_SILVER, WIND_CYAN, punchFade * 0.78, cam);
            doubleRing(b, ps, f.pos.add(d.scale(-0.5 - exp * 2.4)), d, 4.6 * (0.35 + 0.75 * exp), 0.32 * (0.6 + 0.4 * wl),
                WIND_SILVER, WIND_TINT, punchFade * 0.72, cam);
            windRing(b, ps, f.pos.add(d.scale(1.2 + exp * 13.0)), d, 2.5 * (0.40 + 0.80 * exp), 0.24 * (0.6 + 0.4 * wl),
                ((int) (210 * punchFade) << 24) | (WIND_WHITE & 0xFFFFFF), cam);
        } else {
            // 无方向参数（如净土守护者）：全向强拳风 + 升腾音爆锥
            Vec3 up = new Vec3(0, 1, 0);
            machCone(b, ps, f.pos.add(0, -0.5 + exp * 1.4, 0), up, 7.8 * (0.45 + 0.55 * exp), 4.8 * (0.35 + 0.65 * exp),
                (int) (185 * punchFade), (int) (14 * punchFade), WIND_SILVER);
            doubleRing(b, ps, f.pos.add(0, 0.2 + exp * 1.5, 0), up, 6.4 * (0.30 + 0.85 * exp), 0.45 * (0.6 + 0.4 * wl),
                WIND_WHITE, WIND_TINT, punchFade, cam);
            doubleRing(b, ps, f.pos.add(0, 0.8 + exp * 3.4, 0), up, 4.6 * (0.35 + 0.85 * exp), 0.38 * (0.6 + 0.4 * wl),
                WIND_WHITE, WIND_CYAN, punchFade * 0.9, cam);
        }

        // ③ 水平径向 9 格扩散冲击波环（全模式共用）
        doubleRing(b, ps, f.pos, new Vec3(0, 1, 0), 1.6 + 7.4 * exp, 0.44 * (0.55 + 0.45 * wl),
            WIND_WHITE, WIND_CYAN, punchFade * 0.85, cam);

        // ④ 48 道高速气浪风压线条
        for (WindStreak ws : f.windStreaks) {
            double advance = ws.speed() * (age * 1.15 + 0.55);
            Vec3 head = f.pos.add(ws.dir().scale(advance));
            Vec3 tail = head.subtract(ws.dir().scale(ws.length() * (0.55 + 0.45 * wl)));
            int headAlpha = (int) ((ws.radial() ? 195 : 235) * punchFade);
            int rgb = ws.radial() ? (WIND_CYAN & 0xFFFFFF) : (WIND_WHITE & 0xFFFFFF);
            taperedRibbon(b, ps, tail, head, ws.width() * 0.16, ws.width(),
                ((int) (headAlpha * 0.08) << 24) | rgb, (headAlpha << 24) | rgb, cam);
        }
    }

    private static void doubleRing(BufferBuilder b, PoseStack ps, Vec3 c, Vec3 dir, double r, double thick,
                                   int innerRgb, int outerRgb, double fade, Vec3 cam) {
        int outA = (int) Math.min(255, 130 * fade);
        int inA = (int) Math.min(255, 230 * fade);
        windRing(b, ps, c, dir, r, thick * 1.55, (outA << 24) | (outerRgb & 0xFFFFFF), cam);
        windRing(b, ps, c, dir, r, thick * 0.65, (inA << 24) | (innerRgb & 0xFFFFFF), cam);
    }

    private static void drawDistortionCore(BufferBuilder b, PoseStack ps, Vec3 pos, double age, Vec3 cam) {
        double p = age / 3.6;
        double radius = p < 0.35 ? (0.35 + (p / 0.35) * 1.15) : (1.50 * (1.0 - (p - 0.35) / 0.65));
        if (radius < 0.05) return;
        double fade = 1.0 - p * 0.85;
        int redA = (int) (210 * fade);
        int blkA = (int) (250 * fade);
        quad(b, ps, pos, radius * 1.55, ((int) (redA * 0.45) << 24) | (DARK_RED & 0xFFFFFF), cam);
        quad(b, ps, pos, radius * 1.18, (redA << 24) | (RED & 0xFFFFFF), cam);
        quad(b, ps, pos, radius * 0.85, (blkA << 24) | (BLACK & 0xFFFFFF), cam);
    }

    private static void drawPolyline(BufferBuilder b, PoseStack ps, Vec3 origin, Vec3[] pts, double baseWidth,
                                     double phase, double reach, double age, double life, double flashCore, Vec3 cam) {
        int segs = pts.length - 1;
        if (segs <= 0) return;
        double maxSeg = reach * segs;
        for (int s = 0; s < segs; s++) {
            if (s >= maxSeg) break;
            double frac = Math.min(1.0, maxSeg - s);
            Vec3 a = origin.add(pts[s]).add(quiver(age, s, phase));
            Vec3 zFull = origin.add(pts[s + 1]).add(quiver(age, s + 1, phase));
            Vec3 z = frac < 0.999 ? a.lerp(zFull, frac) : zFull;

            double wave = Math.sin((age * 2.0 + s * 1.4) * 1.85 + phase);
            if (wave < -0.45 && age > 2.5) continue;

            double t0 = Math.max(0.10, 1.0 - (s / (double) segs) * 0.90);
            double t1 = Math.max(0.06, 1.0 - ((s + frac) / (double) segs) * 0.94);
            int alpha = (int) ((0.48 + 0.52 * Math.abs(wave)) * life * 255);
            double w0 = baseWidth * t0, w1 = baseWidth * t1;

            // 外层暗红微晕 → 中层猩红锐边 → 内层极纯黑芯（锥形平滑收尖）
            taperedRibbon(b, ps, a, z, w0 * 2.25 + 0.025, w1 * 2.25 + 0.015,
                ((int) (alpha * 0.30) << 24) | (DARK_RED & 0xFFFFFF), ((int) (alpha * 0.28) << 24) | (DARK_RED & 0xFFFFFF), cam);
            taperedRibbon(b, ps, a, z, w0 * 1.55 + 0.012, w1 * 1.55 + 0.008,
                ((int) (alpha * 0.88) << 24) | (RED & 0xFFFFFF), ((int) (alpha * 0.85) << 24) | (RED & 0xFFFFFF), cam);
            taperedRibbon(b, ps, a, z, w0, w1,
                (alpha << 24) | (BLACK & 0xFFFFFF), (alpha << 24) | (BLACK & 0xFFFFFF), cam);
            if (flashCore > 0.02) {
                taperedRibbon(b, ps, a, z, w0 * 0.38, w1 * 0.30,
                    ((int) (flashCore * 235) << 24) | (FLASH_CORE & 0xFFFFFF), ((int) (flashCore * 220) << 24) | (FLASH_CORE & 0xFFFFFF), cam);
            }
        }
    }

    // ---------------------------------------------------------------- 几何工具
    private static Vec3[] buildPolyline(Vec3 dir, double totalLen, int seg, double jaggedness, Random rnd) {
        Vec3[] pts = new Vec3[seg + 1];
        pts[0] = Vec3.ZERO;
        Vec3[] basis = ortho(dir);
        Vec3 e1 = basis[0], e2 = basis[1];
        double step = totalLen / seg;
        double lat1 = 0, lat2 = 0;
        for (int s = 1; s <= seg; s++) {
            double env = Math.sin((s / (double) seg) * Math.PI);
            lat1 = lat1 * 0.25 + (rnd.nextDouble() - 0.5) * 2.0 * step * jaggedness * (0.45 + 0.90 * env);
            lat2 = lat2 * 0.25 + (rnd.nextDouble() - 0.5) * 2.0 * step * jaggedness * (0.45 + 0.90 * env);
            pts[s] = dir.scale(s * step).add(e1.scale(lat1)).add(e2.scale(lat2));
        }
        return pts;
    }

    private static Vec3 quiver(double age, int seg, double phase) {
        if (seg == 0) return Vec3.ZERO;
        double q = 0.055;
        return new Vec3(
            Math.sin(age * 3.1 + seg * 2.3 + phase) * q,
            Math.cos(age * 2.7 + seg * 1.9 + phase) * q,
            Math.sin(age * 2.4 - seg * 2.1 + phase) * q
        );
    }

    private static Vec3 randomUnit(Random rnd) {
        double z = rnd.nextDouble() * 2.0 - 1.0;
        double a = rnd.nextDouble() * Math.PI * 2.0;
        double r = Math.sqrt(Math.max(0.0, 1.0 - z * z));
        return new Vec3(r * Math.cos(a), z, r * Math.sin(a));
    }

    private static Vec3[] ortho(Vec3 dir) {
        Vec3 n = dir.lengthSqr() < 1e-6 ? FALLBACK : dir.normalize();
        Vec3 ref = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 e1 = n.cross(ref).normalize();
        Vec3 e2 = n.cross(e1).normalize();
        return new Vec3[]{e1, e2};
    }

    private static void machCone(BufferBuilder b, PoseStack ps, Vec3 apex, Vec3 dir, double len, double baseRadius,
                                 int frontAlpha, int backAlpha, int rgb) {
        if (frontAlpha <= 2 && backAlpha <= 2) return;
        Vec3[] basis = ortho(dir);
        Vec3 e1 = basis[0], e2 = basis[1];
        Vec3 baseCenter = apex.add(dir.scale(len));
        int colFront = (Math.min(255, Math.max(0, frontAlpha)) << 24) | (rgb & 0xFFFFFF);
        int colBack = (Math.min(255, Math.max(0, backAlpha)) << 24) | (rgb & 0xFFFFFF);
        int seg = 24;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
            Vec3 rim0 = baseCenter.add(e1.scale(Math.cos(a0) * baseRadius)).add(e2.scale(Math.sin(a0) * baseRadius));
            Vec3 rim1 = baseCenter.add(e1.scale(Math.cos(a1) * baseRadius)).add(e2.scale(Math.sin(a1) * baseRadius));
            Vec3 neck0 = apex.lerp(rim0, 0.10);
            Vec3 neck1 = apex.lerp(rim1, 0.10);
            v(b, ps, neck0, colFront);
            v(b, ps, neck1, colFront);
            v(b, ps, rim1, colBack);
            v(b, ps, rim0, colBack);
        }
    }

    private static void sparkQuad(BufferBuilder b, PoseStack ps, Vec3 p, double size, double life, double age, double phase, Vec3 cam) {
        double wave = Math.sin(age * 2.1 + phase);
        if (wave < -0.30) return;
        int a = (int) ((0.35 + 0.65 * Math.abs(wave)) * life * 255);
        quad(b, ps, p, size * 1.9, ((int) (a * 0.55) << 24) | (RED & 0xFFFFFF), cam);
        quad(b, ps, p, size, (a << 24) | (BLACK & 0xFFFFFF), cam);
    }

    private static void ribbon(BufferBuilder b, PoseStack ps, Vec3 a, Vec3 z, double half, int color, Vec3 cam) {
        Vec3 mid = a.lerp(z, 0.5), across = z.subtract(a).cross(cam.subtract(mid));
        if (across.lengthSqr() < 1e-8) across = FALLBACK;
        Vec3 side = across.normalize().scale(half);
        Client.quad(b, ps, a.add(side), z.add(side), z.subtract(side), a.subtract(side), color);
    }

    private static void taperedRibbon(BufferBuilder b, PoseStack ps, Vec3 a, Vec3 z, double halfA, double halfZ,
                                      int colA, int colZ, Vec3 cam) {
        Vec3 mid = a.lerp(z, 0.5), across = z.subtract(a).cross(cam.subtract(mid));
        if (across.lengthSqr() < 1e-8) across = FALLBACK;
        Vec3 n = across.normalize();
        Vec3 sA = n.scale(halfA), sZ = n.scale(halfZ);
        v(b, ps, a.add(sA), colA);
        v(b, ps, z.add(sZ), colZ);
        v(b, ps, z.subtract(sZ), colZ);
        v(b, ps, a.subtract(sA), colA);
    }

    private static void v(BufferBuilder b, PoseStack ps, Vec3 p, int color) {
        b.vertex(ps.last().pose(), (float) p.x, (float) p.y, (float) p.z)
            .color((color >> 16) & 255, (color >> 8) & 255, color & 255, (color >>> 24) & 255)
            .endVertex();
    }

    private static void quad(BufferBuilder b, PoseStack ps, Vec3 c, double r, int color, Vec3 cam) {
        Vec3 n = cam.subtract(c);
        n = n.lengthSqr() < 1e-6 ? FALLBACK : n.normalize();
        Vec3 up = new Vec3(0, 1, 0).subtract(n.scale(new Vec3(0, 1, 0).dot(n)));
        if (up.lengthSqr() < 1e-4) up = new Vec3(1, 0, 0).subtract(n.scale(n.x));
        up = up.normalize();
        Vec3 right = n.cross(up).normalize();
        Vec3 u = up.scale(r).add(right.scale(r)), w = up.scale(r).subtract(right.scale(r));
        Client.quad(b, ps, c.add(u), c.add(w), c.subtract(u), c.subtract(w), color);
    }

    /** 垂直于 {@code dir} 的 24 段平滑圆环。 */
    private static void windRing(BufferBuilder b, PoseStack ps, Vec3 c, Vec3 dir, double r, double thick, int color, Vec3 cam) {
        Vec3[] basis = ortho(dir);
        Vec3 e1 = basis[0], e2 = basis[1];
        int seg = 24;
        for (int i = 0; i < seg; i++) {
            double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
            Vec3 p0 = c.add(e1.scale(Math.cos(a0) * r)).add(e2.scale(Math.sin(a0) * r));
            Vec3 p1 = c.add(e1.scale(Math.cos(a1) * r)).add(e2.scale(Math.sin(a1) * r));
            Vec3 mid = p0.lerp(p1, 0.5), across = p1.subtract(p0).cross(cam.subtract(mid));
            if (across.lengthSqr() < 1e-8) continue;
            Vec3 side = across.normalize().scale(thick);
            Client.quad(b, ps, p0.add(side), p1.add(side), p1.subtract(side), p0.subtract(side), color);
        }
    }

    // ---------------------------------------------------------------- 实机自检（仅 .bf_selftest 存在时运行）
    private static void runSelfTest(Minecraft mc, long now) {
        if (mc.screen != null) mc.setScreen(null);
        stTick++;
        if (stStage == 0) {
            if (stTick == 2) mc.player.setXRot(-10f);
            if (stTick < 22) return;
            Vec3 look = mc.player.getLookAngle().multiply(1, 0, 1);
            if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
            else look = look.normalize();
            Vec3 right = new Vec3(-look.z, 0, look.x).normalize();
            stPos = mc.player.getEyePosition().add(look.scale(12.0)).add(0, 3.2, 0);
            stDir = right.scale(0.84).add(look.scale(0.50)).add(0, 0.16, 0).normalize();
            play(stPos, stDir);
            stLastBorn = now;
            stStage = 1;
            LogUtils.getLogger().info("[黑闪自检] 单次触发 at={} dir={}", stPos, stDir);
        } else if (stStage == 1 && now - stLastBorn >= 2) {
            grab(mc, "bf_t2");
            stStage = 2;
        } else if (stStage == 2 && now - stLastBorn >= 5) {
            grab(mc, "bf_t5");
            stStage = 3;
        } else if (stStage == 3 && now - stLastBorn >= 10) {
            grab(mc, "bf_t10");
            stStage = 4;
        } else if (stStage == 4 && now - stLastBorn >= 19) {
            LogUtils.getLogger().info("[黑闪自检] 单次消散检查 FLASHES={}", FLASHES.size());
            grab(mc, "bf_clean");
            stStage = 5;
        } else if (stStage == 5 && now - stLastBorn >= 21) {
            play(stPos.add(-1.5, 0.0, 0.0), stDir);
            stLastBorn = now;
            stStage = 6;
        } else if (stStage == 6 && now - stLastBorn >= 3) {
            play(stPos.add(0.2, 0.6, 0.3), stDir);
            stStage = 7;
        } else if (stStage == 7 && now - stLastBorn >= 6) {
            play(stPos.add(1.8, 1.0, 0.6), stDir);
            stLastBorn = now;
            stStage = 8;
        } else if (stStage == 8 && now - stLastBorn >= 3) {
            grab(mc, "bf_burst");
            stStage = 9;
        } else if (stStage == 9 && now - stLastBorn >= 19) {
            LogUtils.getLogger().info("[黑闪自检] 连发消散检查 FLASHES={}", FLASHES.size());
            grab(mc, "bf_burst_clean");
            stStage = 10;
        }
    }

    private static void grab(Minecraft mc, String name) {
        try {
            new File(mc.gameDirectory, "screenshots").mkdirs();
            net.minecraft.client.Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), v -> {});
            LogUtils.getLogger().info("[黑闪自检] 截图 {}", name);
        } catch (Throwable t) {
            LogUtils.getLogger().error("[黑闪自检] 截图失败", t);
        }
    }

    private BlackFlashRender() {}
}
