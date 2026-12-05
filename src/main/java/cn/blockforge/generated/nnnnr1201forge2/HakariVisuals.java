package cn.blockforge.generated.nnnnr1201forge2;

import character.hakari.HakariFx;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Vector3f;
import static character.hakari.HakariCombat.COIN_TOSS_TICKS;
import static character.hakari.HakariCombat.DOOR_FALL_TICKS;
import static character.hakari.HakariCombat.LOVE_TRAIN_TRAVEL_TICKS;
import static character.hakari.HakariCombat.LOVE_TRAIN_WARMUP_TICKS;
import static cn.blockforge.generated.nnnnr1201forge2.HakariMesh.*;

/** Short-lived scene geometry; all steel ball trajectories and scorch marks are cosmetic. */
public final class HakariVisuals {
    private record Shot(Network.Effect fx, long born, List<Vec3> bed) {}
    private record Ghost(Frame frame, long born, boolean red, double punch) {}
    private static final class Ball {
        Vec3 pos, prev, vel;
        int life, bounces;
        boolean audible;
        final int color;
        final double twist, radius;
        Ball(Vec3 pos, Vec3 vel, int life, boolean audible, int color, double twist, double radius) {
            this.pos = this.prev = pos; this.vel = vel; this.life = life; this.audible = audible;
            this.color = color; this.twist = twist; this.radius = radius;
        }
    }

    private static final List<Shot> shots = new ArrayList<>();
    private static final List<Ghost> trails = new ArrayList<>();
    private static final List<Ball> balls = new ArrayList<>();
    private static final Map<Integer, Long> auras = new HashMap<>();
    private static final int[] SPECTRUM = {0x8bf2ff, 0xffa6db, 0xc1bbff, 0xffde7a, 0xa2ffe4};
    private static final ParticleOptions GOLD = new DustParticleOptions(new Vector3f(1f, .69f, .14f), .95f);
    private static final ParticleOptions RED = new DustParticleOptions(new Vector3f(.99f, .12f, .21f), .85f);
    private static final ParticleOptions GLASS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState());
    private static final int COIN_TOSS = COIN_TOSS_TICKS, DOOR_IMPACT = DOOR_FALL_TICKS, TRAIN_IGNITION = LOVE_TRAIN_WARMUP_TICKS;

    static void clear() { shots.clear(); trails.clear(); balls.clear(); auras.clear(); }
    static void jackpot(Network.Effect e, long now) { auras.put(e.owner(), now + e.life()); }
    static void endJackpot(int id) { auras.remove(id); }

    static void add(Network.Effect raw, ClientLevel level) {
        var e = raw;
        var mc = Minecraft.getInstance();
        long now = level.getGameTime();
        if (mc.player == null || e.position().distanceToSqr(mc.player.position()) > 100 * 100) return;
        int skill = switch (e.kind()) {
            case HakariFx.SPARK -> 3003;
            case HakariFx.COIN -> 3004;
            case HakariFx.CHEAT -> 3005;
            case HakariFx.LOVE_TRAIN -> 3011;
            default -> 0;
        };
        if (skill != 0) CastHands.hakari(e.owner(), skill, skill == 3004 ? 10 : 8);
        switch (e.kind()) {
            case HakariFx.JACKPOT -> {
                burst(level, e.position().add(0, 1.4, 0), ParticleTypes.FIREWORK, 64, 1.45, e.seed());
                burst(level, e.position().add(0, 1.25, 0), GOLD, 40, 2.5, e.seed());
                e = new Network.Effect(e.kind(), e.owner(), e.position(), e.direction(), e.size(), 26, e.seed());
            }
            case HakariFx.DOOR -> HakariClient.sound("door_valve", e.position().add(0, 5, 0), .95f);
            case HakariFx.BLOCK -> {
                int owner = e.owner();
                if (e.size() > 1.2f) {
                    shots.removeIf(s -> s.fx.kind() == HakariFx.BLOCK && s.fx.owner() == owner);
                    HakariClient.sound("door_valve", guardBase(e).add(0, .5, 0), .7f);
                    burst(level, guardBase(e), ParticleTypes.POOF, 10, .55, e.seed());
                } else {
                    // Replace the previous visual, not its gameplay duration; the opening timestamp is retained.
                    Shot opening = shots.stream().filter(s -> s.fx.kind() == HakariFx.BLOCK && s.fx.owner() == owner).findFirst().orElse(null);
                    if (opening != null) shots.remove(opening);
                    int left = opening == null ? e.life() : Math.max(e.life(), (int) (opening.born + opening.fx.life() - now));
                    e = new Network.Effect(e.kind(), e.owner(), e.position(), e.direction(), 1f, left, e.seed());
                    HakariClient.sound("guard_scrape", guardBase(e).add(0, 1.65, 0), .94f);
                    burst(level, guardBase(e).add(0, 1.7, 0), ParticleTypes.ELECTRIC_SPARK, 18, .95, e.seed());
                }
            }
            case HakariFx.TRAIN -> HakariClient.sound("rush", e.position().add(heading(e.direction()).scale(e.size() * .55)), 1.05f);
            case HakariFx.TRAIN_HIT -> {
                burst(level, e.position(), GLASS, 23, .77, e.seed());
                HakariClient.sound("glass", e.position(), .76f);
            }
            case HakariFx.SPARK -> {
                scatter(e);
                HakariClient.sound("balls", e.position(), .88f);
                return;
            }
            case HakariFx.BALL_HIT -> {
                burst(level, e.position(), ParticleTypes.CRIT, 12, .65, e.seed());
                HakariClient.sound("balls_hit", e.position(), .69f);
                return;
            }
            case HakariFx.COIN -> HakariClient.sound("coin_toss", e.position().add(0, 1.6, 0), .84f);
            case HakariFx.CHEAT -> HakariClient.sound("error", e.position(), .87f);
            case HakariFx.REVERSAL -> HakariClient.sound("reversal", e.position(), 1.08f);
            case HakariFx.ENDLESS_HIT -> {
                Vec3 dir = heading(e.direction());
                ghost(new Frame(e.position().subtract(dir.scale(.25)), dir), now, false, .84);
                burst(level, e.position().add(dir.scale(.64)).add(0, 1.13, 0), GOLD, 7, .46, e.seed());
                return;
            }
            default -> { }
        }
        if (shots.size() == 128) shots.remove(0);
        List<Vec3> bed = e.kind() == HakariFx.LOVE_TRAIN ? trackBed(e, level) : List.of();
        shots.add(new Shot(e, now, bed));
    }

    private static Vec3 guardBase(Network.Effect e) { return e.position().add(heading(e.direction()).scale(1.52)); }
    private static Vec3 actorPos(ClientLevel level, Network.Effect e, float partial) {
        var entity = level.getEntity(e.owner());
        return entity == null ? e.position() : entity.getPosition(partial);
    }
    private static List<Vec3> trackBed(Network.Effect e, ClientLevel level) {
        var player = Minecraft.getInstance().player;
        if (player == null) return List.of();
        List<Vec3> bed = new ArrayList<>();
        for (int i = 0; i < Math.ceil(e.size()); i++) {
            Vec3 at = e.position().add(heading(e.direction()).scale(i + .5));
            var hit = level.clip(new ClipContext(at.add(0, 1.25, 0), at.add(0, -3, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            bed.add(hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(0, .041, 0) : at.add(0, .045, 0));
        }
        return bed;
    }

    private static void scatter(Network.Effect e) {
        Random rng = new Random(e.seed());
        Vec3 d = e.direction().normalize(), s = side(heading(d));
        Vec3 u = d.cross(s).normalize();
        int count = Minecraft.getInstance().options.particles().get() == net.minecraft.client.ParticleStatus.MINIMAL ? 23 : 54;
        for (int i = 0; i < count; i++) {
            Vec3 pos = e.position().add(d.scale(.64)).add(s.scale(i % 2 == 0 ? -.37 : .37)).add(0, -.35, 0);
            Vec3 v = d.add(s.scale((rng.nextDouble() - .5) * 1.58)).add(u.scale((rng.nextDouble() - .5) * .9))
                .normalize().scale(1.12 + rng.nextDouble() * .98);
            if (balls.size() == 288) balls.remove(0);
            balls.add(new Ball(pos, v, 19 + rng.nextInt(10), i % 12 == 0,
                SPECTRUM[rng.nextInt(SPECTRUM.length)], rng.nextDouble() * 5, .065 + rng.nextDouble() * .044));
        }
    }

    static void tick(ClientLevel level) {
        long now = level.getGameTime();
        var local = Minecraft.getInstance().player;
        if (local == null) return;
        auras.entrySet().removeIf(a -> a.getValue() <= now);
        trails.removeIf(t -> now - t.born >= 9);
        for (var it = balls.iterator(); it.hasNext();) {
            Ball b = it.next();
            if (--b.life <= 0) { it.remove(); continue; }
            b.prev = b.pos;
            Vec3 end = b.pos.add(b.vel);
            var hit = level.clip(new ClipContext(b.pos, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, local));
            if (hit.getType() == HitResult.Type.BLOCK) {
                Vec3 n = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
                b.pos = hit.getLocation().add(n.scale(.015));
                b.vel = b.vel.subtract(n.scale(2 * b.vel.dot(n))).scale(.62);
                if (b.audible && b.bounces == 0) HakariClient.sound("balls_hit", b.pos, .29f);
                if (++b.bounces > 3) { it.remove(); continue; }
            } else b.pos = end;
            b.vel = b.vel.scale(.944).add(0, -.072, 0);
        }
        for (Shot s : shots) {
            var e = s.fx;
            long age = now - s.born;
            Vec3 at = e.position(), dir = heading(e.direction());
            switch (e.kind()) {
                case HakariFx.DOOR -> {
                    if (age > 0 && age < DOOR_IMPACT) {
                        double y = fall(age);
                        for (int side : new int[] {-1, 1}) burst(level, at.add(side(dir).scale(side * e.size() * .5)).add(0, y + 2.75, 0),
                            ParticleTypes.ELECTRIC_SPARK, 2, .35, e.seed() + age + side);
                    }
                    if (age == DOOR_IMPACT) {
                        HakariClient.sound("door_crash", at, 1.03f);
                        if (at.distanceToSqr(local.position()) < 28 * 28) Client.shake(5);
                        burst(level, at.add(0, .25, 0), ParticleTypes.POOF, 27, 1.6, e.seed());
                        burst(level, at.add(0, .18, 0), ParticleTypes.ELECTRIC_SPARK, 35, 1.7, e.seed());
                    }
                }
                case HakariFx.BLOCK -> {
                    if (e.size() <= 1.2f && age == 3) {
                        CastHands.hakari(e.owner(), 3001, 6);
                        HakariClient.sound("guard_punch", guardBase(e).add(dir.scale(.5)).add(0, 1.3, 0), .94f);
                        burst(level, guardBase(e).add(dir.scale(.55)).add(0, 1.3, 0), RED, 18, .65, e.seed());
                    }
                }
                case HakariFx.COIN -> {
                    if (age == COIN_TOSS) {
                        Vec3 actor = actorPos(level, e, 1);
                        HakariClient.sound("coin_land", actor.add(0, 1.12, 0), .88f);
                        burst(level, actor.add(0, 1.23, 0), GOLD, 13, .85, e.seed());
                    }
                }
                case HakariFx.CHEAT -> {
                    if (age % 3 == 0) burst(level, actorPos(level, e, 1).add(0, .12, 0), RED, 3, .65, e.seed() + age);
                }
                case HakariFx.REVERSAL -> {
                    if (age == 8) burst(level, actorPos(level, e, 1).add(dir.scale(.7)).add(0, 1.37, 0), GOLD, 36, 1.22, e.seed());
                }
                case HakariFx.LOVE_TRAIN -> {
                    if (age == TRAIN_IGNITION) {
                        HakariClient.sound("love_train", at.add(dir.scale(5)), 1.12f);
                        if (at.distanceToSqr(local.position()) < 40 * 40) Client.shake(8);
                    }
                    if (age >= TRAIN_IGNITION && age <= TRAIN_IGNITION + LOVE_TRAIN_TRAVEL_TICKS) {
                        double dist = Math.min(e.size(), (age - TRAIN_IGNITION) * e.size() / LOVE_TRAIN_TRAVEL_TICKS);
                        Vec3 head = at.add(dir.scale(dist));
                        for (int k : new int[] {-1, 1}) {
                            Vec3 edge = head.add(side(dir).scale(2.35 * k));
                            var state = level.getBlockState(BlockPos.containing(edge.x, edge.y - .15, edge.z));
                            if (state.isAir()) state = Blocks.DEEPSLATE.defaultBlockState();
                            burst(level, edge.add(0, .18, 0), new BlockParticleOption(ParticleTypes.BLOCK, state), 5, .95, e.seed() + k * age);
                            burst(level, edge.add(0, .37, 0), ParticleTypes.ELECTRIC_SPARK, 4, 1, e.seed() - k * age);
                        }
                    }
                }
                default -> { }
            }
        }
        shots.removeIf(s -> now - s.born >= s.fx.life());
        if ((now & 1) == 0) for (int id : auras.keySet()) {
            var e = level.getEntity(id);
            if (e == null || !e.isAlive() || e.distanceToSqr(local) > 80 * 80) continue;
            Vec3 at = e.position(), dir = heading(e.getLookAngle()), hand = side(dir);
            for (int side : new int[] {-1, 1}) {
                Vec3 palm = at.add(hand.scale(side * e.getBbWidth() * .61)).add(dir.scale(.21)).add(0, e.getBbHeight() * .68, 0);
                level.addParticle(ParticleTypes.SMALL_FLAME, palm.x, palm.y, palm.z, 0, .06, 0);
                if ((now & 3) == 0) burst(level, palm, GOLD, 2, .14, id * 31L + now + side);
            }
            if (at.distanceToSqr(e.xo, e.yo, e.zo) > .004)
                ghost(new Frame(new Vec3(e.xo, e.yo, e.zo), dir), now, false, 0);
        }
    }

    private static void ghost(Frame f, long now, boolean red, double punch) {
        if (trails.size() == 80) trails.remove(0);
        trails.add(new Ghost(f, now, red, punch));
    }

    private static void burst(ClientLevel level, Vec3 pos, ParticleOptions type, int count, double scale, long seed) {
        var rand = new Random(seed);
        for (int i = 0; i < count; i++) {
            double a = rand.nextDouble() * Math.PI * 2, r = rand.nextDouble() * scale;
            level.addParticle(type, pos.x + Math.cos(a) * r, pos.y + rand.nextDouble() * scale * .45,
                pos.z + Math.sin(a) * r, Math.cos(a) * r * .15, rand.nextDouble() * scale * .16, Math.sin(a) * r * .15);
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || (shots.isEmpty() && trails.isEmpty() && balls.isEmpty() && auras.isEmpty())) return;
        var ps = event.getPoseStack();
        var cam = event.getCamera().getPosition();
        var b = Tesselator.getInstance().getBuilder();
        var mesh = new HakariMesh(b, ps, cam);
        float delta = event.getPartialTick();
        double now = mc.level.getGameTime() + delta;
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        try {
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            var sorted = new ArrayList<>(shots);
            sorted.sort(Comparator.comparingDouble((Shot s) -> s.fx.position().distanceToSqr(cam)).reversed());
            for (Shot s : sorted) if (s.fx.position().distanceToSqr(cam) < 112 * 112)
                draw(mesh, s, mc.level, cam, now - s.born, delta);
            for (Ghost g : trails) {
                double alpha = 95 * (1 - phase(now - g.born, 9));
                mesh.ghost(g.frame, 1.03, col(g.red ? 0xff293d : 0xffbe3d, alpha), col(0x9e4721, alpha * .7), g.punch);
            }
            for (Ball b0 : balls) {
                Vec3 p = b0.prev.lerp(b0.pos, delta);
                mesh.line(p.subtract(b0.vel.scale(.48)), p, b0.radius * .43, col(b0.color, 140));
                mesh.octa(p, b0.radius, now * 1.83 + b0.twist, 0xffedf7ff, 0xff627687, col(b0.color, 255));
            }
            for (int id : auras.keySet()) {
                var entity = mc.level.getEntity(id);
                if (entity == null || !entity.isAlive() || entity.distanceToSqr(cam) > 80 * 80) continue;
                Vec3 at = entity.getPosition(delta), dir = heading(entity.getLookAngle());
                boolean firstPerson = entity == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
                double scale = entity.getBbHeight() / 1.64;
                if (!firstPerson) mesh.ghost(new Frame(at, dir), scale,
                    col(0xffb537, 60 + 18 * Math.sin(now * .45)), col(0xff741f, 40), 0);
                for (int j = 0; j < (firstPerson ? 4 : 12); j++) {
                    double a = j * Math.PI / 6 + now * .125;
                    double r = scale * (.55 + Math.sin(now * .4 + j) * .13);
                    Vec3 foot = at.add(Math.cos(a) * r, .1 + Math.abs(Math.sin(now * .17 + j)) * (firstPerson ? .45 : 1.28), Math.sin(a) * r);
                    Vec3 tip = foot.add(Math.cos(a - .70) * .21, firstPerson ? .34 : .62, Math.sin(a - .70) * .21);
                    mesh.line(foot, tip, .08, col(0xff962a, 80));
                    mesh.line(foot.add(0, .06, 0), foot.lerp(tip, .8), .035, col(0xffe785, 147));
                }
            }
            var rendered = b.endOrDiscardIfEmpty();
            if (rendered != null) BufferUploader.drawWithShader(rendered);
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            ps.popPose();
        }
    }

    private static double phase(double t, double length) { return Math.max(0, Math.min(1, t / length)); }
    private static double fall(double t) { return 5.6 * (1 - Math.pow(phase(t, DOOR_IMPACT), 2.35)); }
    private static void draw(HakariMesh m, Shot s, ClientLevel level, Vec3 cam, double t, float delta) {
        var e = s.fx;
        if (t < 0 || t >= e.life()) return;
        Vec3 at = e.position(), dir = heading(e.direction()), x = side(dir);
        Frame f = new Frame(at, dir);
        switch (e.kind()) {
            case HakariFx.DOOR -> {
                double fade = 1 - phase(t - DOOR_IMPACT - 4, e.life() - DOOR_IMPACT - 4);
                m.door(new Frame(at.add(0, fall(t), 0), dir), e.size() * .5, 254 * fade, false);
                if (t < DOOR_IMPACT) {
                    for (int j : new int[] {-1, 1}) m.line(f.p(j * e.size() * .49, fall(t) + .55, 0),
                        f.p(j * e.size() * .49, fall(t) + 3.53, -.05), .045, col(0xffd791, 150));
                    m.ring(at.add(0, .04, 0), .68 + phase(t, DOOR_IMPACT) * 1.48, .031, col(0xeeddbf, 120));
                } else for (int i = 0; i < 3; i++) {
                    double wave = phase(t - DOOR_IMPACT - i * 1.9, 12);
                    if (wave > 0 && wave < 1) m.ring(at.add(0, .08 + wave * .36, 0), .56 + 5.4 * wave, .075, col(0xffe9cb, 212 * (1 - wave)));
                }
            }
            case HakariFx.BLOCK -> {
                boolean crack = e.size() <= 1.2f;
                double alpha = 254 * Math.min(1, (e.life() - t) / 5);
                m.door(new Frame(guardBase(e).add(0, crack ? 0 : .88 * (1 - phase(t, 3)), 0), dir), .92, alpha, crack);
                if (crack && t > 1 && t < 13) {
                    for (int i = 3; i >= 0; i--) {
                        double p = phase(t - i * 1.45, 8);
                        Vec3 step = at.add(dir.scale(p * 2.46)).add(x.scale(Math.sin(p * Math.PI) * .62));
                        m.ghost(new Frame(step, dir), 1, col(0xff273d, (102 - i * 16) * (1 - phase(t-6, 7))), col(0x961c2e, 65), p * .93);
                    }
                    m.line(f.p(.65, 1.25, .9), f.p(.18, 1.33, 4.0), .13 * (1 - phase(t, 14)), col(0xff4c5e, 173));
                }
            }
            case HakariFx.TRAIN -> {
                double k = phase(t, 9), fade = 1 - phase(t - 8, 8);
                double span = Math.max(0, e.size());
                for (int i = 3; i >= 0; i--) {
                    double dist = span * Math.max(0, k - .14 * i);
                    m.train(new Frame(at.add(dir.scale(dist)), dir), 1.12, 2.65, 3.35, false, fade * (i == 0 ? 148 : 41 / (double)i));
                }
                for (int i = 0; i < 14; i++) {
                    double l = Math.sin(i * 1.29) * (1.15 + .1 * (i & 3)), y = .31 + 2.45 * (i % 13) / 12;
                    double z = k * span - (i % 5) * .91;
                    m.line(f.p(l,y,z - 2.8), f.p(l*.9,y+.06,z), .035, col(SPECTRUM[i % 5], 150 * fade));
                }
            }
            case HakariFx.TRAIN_HIT -> {
                double a = 1 - phase(t, e.life());
                for (int i = 0; i < 14; i++) {
                    double angle = i * 2.399;
                    Vec3 p = at.add(dir.scale(t * (.085 + (i % 3) * .042)))
                        .add(x.scale(Math.cos(angle) * t * .08)).add(0, Math.sin(angle) * t * .12 - .011 * t * t, 0);
                    m.octa(p, .10 + (i % 4) * .021, angle + t * .5, col(0xe6feff, a * 230), col(0x719ee9, a * 140), col(0xadffef, a * 193));
                }
            }
            case HakariFx.COIN -> {
                Vec3 actor = actorPos(level, e, delta);
                if (t < COIN_TOSS) {
                    double k = phase(t, COIN_TOSS), y = 1.25 + 4.6 * 4 * k * (1 - k), a = t * 1.39;
                    m.coin(new Frame(actor.add(0, y, 0), new Vec3(Math.sin(a), 0, Math.cos(a))), .68, 255);
                    if (t > 2) m.ring(actor.add(0, y - .21, 0), .9 + .12 * Math.sin(t), .045, col(0xffd871, 129));
                } else {
                    double age = t - COIN_TOSS, fade = Math.min(1, (e.life() - t) / 8);
                    m.ring(actor.add(0, .08, 0), .77 + .10 * Math.sin(t * .33), .043, col(0xffcf42, 204 * fade));
                    m.ring(actor.add(0, 1.87, 0), .5 + .08 * Math.sin(t * .49), .029, col(0xffde74, 174 * fade));
                    for (int i = 0; i < 15; i++) {
                        double q = ((age + i * 2.13) % 22) / 22;
                        Vec3 hand = actor.add(x.scale((i % 2 == 0 ? -.41 : .41) * (1 - q))).add(dir.scale(.25 * (1-q)))
                            .add(Math.sin(i + t * .43) * .15 * (1 - q), .93 + 1.19 * q, Math.cos(i + t * .43) * .15 * (1 - q));
                        m.octa(hand, .041, t + i, col(0xffffd8, 240 * fade), col(0xffa326, 162 * fade), col(0xffe179, 213 * fade));
                    }
                }
            }
            case HakariFx.CHEAT -> {
                Vec3 actor = actorPos(level, e, delta);
                var body = level.getEntity(e.owner());
                Vec3 face = body == null ? dir : heading(body.getLookAngle());
                double fade = Math.min(1, (e.life() - t) / 10);
                if (t < 16) m.slot(new Frame(at.add(x.scale(1.27)).add(dir.scale(.31)).add(0, .51, 0), dir.scale(-1)), 222 * (1 - phase(t - 6, 10)), t, false);
                for (int i = 3; i >= 0; i--) {
                    Vec3 behind = actor.subtract(face.scale(.94 + i * .3)).add(0, 1.24 + Math.sin(t*.5-i) * .08 + i * .065, 0);
                    m.slot(new Frame(behind, face.scale(-1)), (170 - i * 40) * fade, t * 1.6 - i * 2.3, false);
                }
                for (int i = 0; i < 16; i++) {
                    double q = i * Math.PI / 8 + t * .51;
                    Vec3 from = actor.add(Math.cos(q) * .83, .13 + .25 * Math.abs(Math.sin(q * 1.9)), Math.sin(q) * .83);
                    Vec3 back = from.subtract(face.scale(.85)).add(Math.sin(q) * .37, .17, -Math.cos(q) * .37);
                    m.line(from, back, .052, col(0xff3b57, 181 * fade));
                }
            }
            case HakariFx.JACKPOT -> {
                double q = phase(t, e.life());
                for (int i = 0; i < 4; i++) {
                    double p = phase(t - i * 2, 18);
                    if (p > 0 && p < 1) m.ring(at.add(0, .12 + p * .27, 0), .8 + 8 * p, .075, col(0xffcf53, 234 * (1 - p)));
                }
                for (int i = 0; i < 32; i++) {
                    double a = i * 2.39996, r = (2.1 + i % 6 * .63) * q;
                    Vec3 confetti = at.add(Math.cos(a) * r, .96 + (8 + i % 5) * q - 7.0 * q * q, Math.sin(a) * r);
                    m.octa(confetti, .095 + i % 4 * .023, t * .62 + i, col(0xffffef, 240*(1-q)), col(0xff961e, 217*(1-q)), col(0xffc92a, 235*(1-q)));
                }
            }
            case HakariFx.LOVE_TRAIN -> train(m, s, f, t);
            case HakariFx.REVERSAL -> {
                Vec3 actor = actorPos(level, e, delta);
                Vec3 billboard = heading(cam.subtract(actor));
                if (t < 16) {
                    Vec3 cen = actor.add(billboard.scale(.76 + .47 * phase(t, 5))).add(0, 1.35 + .22 * phase(t, 5), 0);
                    m.card(new Frame(cen, billboard), 241 * (1 - phase(t - 8, 8)), Math.pow(Math.max(0, t - 7), 1.47) * .077);
                }
                if (t >= 5) m.slot(new Frame(actor.add(0, 2.31 + .13 * Math.sin(t * .26), 0), billboard),
                    250 * (1 - phase(t - 24, 8)), t, true);
            }
            default -> { }
        }
    }

    private static void train(HakariMesh m, Shot s, Frame f, double t) {
        double progress = phase(t - TRAIN_IGNITION, LOVE_TRAIN_TRAVEL_TICKS);
        double len = s.fx.size(), head = progress * len;
        double fade = Math.min(1, (s.fx.life() - t) / 12);
        for (int i = 0; i < s.bed.size(); i++) {
            Vec3 ground = s.bed.get(i);
            var bed = new Frame(ground, f.fwd());
            if (t < TRAIN_IGNITION + 10) {
                double jitter = Math.sin(i * 2.48) * .58;
                double glow = (1 - phase(t - TRAIN_IGNITION, 10)) * Math.min(1, (t + 1) / 5);
                m.line(bed.p(jitter - .62, .06, -.47), bed.p(-jitter, .10, .07), .049, col(0xffc851, 244 * glow));
                m.line(bed.p(-jitter, .10, .07), bed.p(jitter * .59 + .9, .08, .48), .065, col(0xffe8a1, 208 * glow));
                if (i < 8 && i % 2 == 0) m.line(bed.p(jitter, .10, 0), bed.p(jitter * .59, 1.8 + .33 * i, .06), .14, col(0xffaf34, 106 * glow));
            }
            if (i <= head && t >= TRAIN_IGNITION) {
                double r = 2.12 + .21 * Math.sin(i * 1.78);
                m.quad(bed.p(-r, .030, -.50), bed.p(r, .030, -.50), bed.p(r-.1, .030, .50), bed.p(-r+.1, .030, .50), col(0x170d14, 155 * fade));
                m.line(bed.p(-1.68, .052, 0), bed.p(1.68, .052, 0), .047, col(0x6f4023, 196 * fade));
                for (int side : new int[] {-1, 1}) {
                    m.line(bed.p(side * 1.22, .061, -.51), bed.p(side * 1.22, .061, .51), .06, col(0x3c2525, 234 * fade));
                    m.line(bed.p(side * 1.29, .061, -.51), bed.p(side * 1.29, .061, .51), .021, col(0xeda63d, 151 * fade));
                }
            }
        }
        if (t >= TRAIN_IGNITION && t < TRAIN_IGNITION + 29) {
            double rise = phase(t - TRAIN_IGNITION, 6);
            double a = (1 - phase(t - TRAIN_IGNITION - 19, 10)) * Math.min(1, .3 + rise);
            for (int car = 2; car >= 0; car--) {
                double end = head - car * 5.65;
                if (end < 0 && rise < 1) continue;
                m.train(new Frame(f.p(0, -3.12 * (1 - rise) + .35, end), f.fwd()), car == 0 ? 2.52 : 2.35,
                    car == 0 ? 4.75 : 4.48, 5.22, true, 229 * a);
            }
            for (int i = 0; i < 16; i++) {
                double x = Math.sin(i * 2.13) * 3.02, y = .45 + i % 7 * .59;
                m.line(f.p(x, y, head - 2 - i % 7), f.p(x*.85, y + .09, head + i % 3), .079, col(0xffdc63, 161 * a));
            }
        }
    }

    private HakariVisuals() {}
}
