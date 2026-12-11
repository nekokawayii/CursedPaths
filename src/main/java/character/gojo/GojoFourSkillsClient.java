package character.gojo;

import cn.blockforge.generated.nnnnr1201forge2.Client;
import cn.blockforge.generated.nnnnr1201forge2.GojoBranches;
import cn.blockforge.generated.nnnnr1201forge2.GojoFx;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.*;

/**
 * 五条悟四技（「苍」「赫」「茈」「无限制茈」）全新 3D 程序化 GLSL 视觉特效与同步音效管线（客户端专用）。
 *
 * <p>由 {@code CharacterClient.install()} 显式接线，不加 {@code @Mod.EventBusSubscriber}，
 * 专用服务端绝不会加载本类；只负责视觉渲染、动态粒子与立体声效，不改动任何服务端伤害、范围、冷却或网络逻辑。
 */
public final class GojoFourSkillsClient {
    private static final int MAX_ORBS = 48;
    private static final int MAX_CHARGES = 24;
    private static final int MAX_BEAMS = 12;
    private static final int MAX_BURSTS = 32;
    private static final int MAX_CONES = 12;

    // 专属粒子色彩（与动画参考一致）
    private static final DustParticleOptions DUST_BLUE_DEEP = new DustParticleOptions(new Vector3f(0.10f, 0.48f, 1.0f), 1.05f);
    private static final DustParticleOptions DUST_BLUE_CYAN = new DustParticleOptions(new Vector3f(0.32f, 0.90f, 1.0f), 0.78f);
    private static final DustParticleOptions DUST_RED_CRIMSON = new DustParticleOptions(new Vector3f(1.0f, 0.12f, 0.18f), 1.05f);
    private static final DustParticleOptions DUST_RED_ORANGE = new DustParticleOptions(new Vector3f(1.0f, 0.52f, 0.18f), 0.80f);
    private static final DustParticleOptions DUST_PURPLE_VOID = new DustParticleOptions(new Vector3f(0.48f, 0.12f, 0.95f), 1.15f);
    private static final DustParticleOptions DUST_PURPLE_NEON = new DustParticleOptions(new Vector3f(0.84f, 0.34f, 1.0f), 0.92f);
    private static final DustParticleOptions DUST_WHITE_HOT = new DustParticleOptions(new Vector3f(0.98f, 0.96f, 1.0f), 0.75f);

    private enum OrbType { BLUE, RED, PURPLE_STD, PURPLE_TAP, PURPLE_CHANT_200 }
    private enum ChargeType { RED_MAX, RED_BURST, PURPLE_TAP, PURPLE_GATHER, PURPLE_GATHER_SPIN }
    private enum BurstType { BLUE_COLLAPSE, RED_EXPLODE, PURPLE_FORM, PURPLE_FORM_200, PURPLE_TAP_POP, PURPLE_HIT, BIG_BANG, UNLIMITED_HOLLOW }

    private static final class TrackedConeBlast {
        final Vec3 origin;
        final Vec3 dir;
        final double range;
        final double halfAngleRad;
        final int life;
        final long bornTick;

        TrackedConeBlast(Vec3 origin, Vec3 dir, double range, double halfAngleDeg, int life, long bornTick) {
            this.origin = origin;
            this.dir = dir;
            this.range = range;
            this.halfAngleRad = Math.toRadians(halfAngleDeg);
            this.life = life;
            this.bornTick = bornTick;
        }
    }

    private static final class TrackedOrb {
        final OrbType type;
        Vec3 prevPos;
        Vec3 pos;
        Vec3 dir;
        float size;
        final long bornTick;
        long lastTick;
        long lastAmbientSoundTick;
        final ArrayDeque<Vec3> trail = new ArrayDeque<>();

        TrackedOrb(OrbType type, Vec3 pos, Vec3 dir, float size, long now) {
            this.type = type;
            this.prevPos = pos;
            this.pos = pos;
            this.dir = dir;
            this.size = size;
            this.bornTick = now;
            this.lastTick = now;
            this.lastAmbientSoundTick = now;
            this.trail.addLast(pos);
        }
    }

    private static final class TrackedCharge {
        final ChargeType type;
        final int ownerId;
        Vec3 prevPos;
        Vec3 pos;
        float size;
        float progress; // [0..1]
        final long bornTick;
        long lastTick;
        long lastSoundTick;
        int chantStage;

        TrackedCharge(ChargeType type, int ownerId, Vec3 pos, float size, float progress, long now) {
            this.type = type;
            this.ownerId = ownerId;
            this.prevPos = pos;
            this.pos = pos;
            this.size = size;
            this.progress = progress;
            this.bornTick = now;
            this.lastTick = now;
            this.lastSoundTick = now - 20;
        }
    }

    private static final class TrackedBeam {
        final Vec3 from;
        final Vec3 dir;
        final double length;
        final float width;
        final int life;
        final long bornTick;

        TrackedBeam(Vec3 from, Vec3 dir, double length, float width, int life, long bornTick) {
            this.from = from;
            this.dir = dir;
            this.length = length;
            this.width = width;
            this.life = life;
            this.bornTick = bornTick;
        }
    }

    private static final class TrackedBurst {
        final BurstType type;
        final Vec3 pos;
        final float radius;
        final int life;
        final long bornTick;
        long lastTickParticle;

        TrackedBurst(BurstType type, Vec3 pos, float radius, int life, long bornTick) {
            this.type = type;
            this.pos = pos;
            this.radius = radius;
            this.life = life;
            this.bornTick = bornTick;
            this.lastTickParticle = bornTick - 1;
        }
    }

    private static boolean installed;
    private static ShaderInstance orbShader;
    private static ShaderInstance beamShader;
    private static boolean shaderWarned;

    private static long tick;
    private static final Map<Long, TrackedOrb> ORBS = new LinkedHashMap<>();
    private static final Map<String, TrackedCharge> CHARGES = new LinkedHashMap<>();
    private static final List<TrackedBeam> BEAMS = new ArrayList<>();
    private static final List<TrackedBurst> BURSTS = new ArrayList<>();
    private static final List<TrackedConeBlast> CONES = new ArrayList<>();

    private static final boolean GOJO_SELFTEST = Boolean.getBoolean("gojo.selftest");
    private static int stTick = 0;
    private static boolean stDone = false;

    private GojoFourSkillsClient() {}

    // ------------------------------------------------------------ 安装与生命周期

    public static void install() {
        if (installed) return;
        installed = true;
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(GojoFourSkillsClient::registerShaders);
        MinecraftForge.EVENT_BUS.addListener(GojoFourSkillsClient::onRenderLevel);
    }

    private static void registerShaders(RegisterShadersEvent e) {
        orbShader = null;
        beamShader = null;
        shaderWarned = false;
        try {
            e.registerShader(
                new ShaderInstance(
                    e.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "gojo_limitless_orb"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                s -> orbShader = s
            );
            e.registerShader(
                new ShaderInstance(
                    e.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "gojo_limitless_beam"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                s -> beamShader = s
            );
        } catch (IOException | RuntimeException ex) {
            shaderWarned = true;
            LogUtils.getLogger().warn("[五条悟四技特效] 核心 3D 着色器加载失败，自动回退基础顶点渲染", ex);
        }
    }

    public static void clear() {
        ORBS.clear();
        CHARGES.clear();
        BEAMS.clear();
        BURSTS.clear();
        CONES.clear();
        tick = 0;
    }

    public static void tick() {
        tick++;
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;

        // 过期清理 & 持续动态粒子/低鸣音效
        Iterator<Map.Entry<Long, TrackedOrb>> oit = ORBS.entrySet().iterator();
        while (oit.hasNext()) {
            TrackedOrb orb = oit.next().getValue();
            if (tick - orb.lastTick > 7) {
                oit.remove();
                continue;
            }
            if (level != null && !mc.isPaused()) {
                emitOrbParticles(level, orb);
                emitOrbAmbientSound(level, orb);
            }
        }

        Iterator<Map.Entry<String, TrackedCharge>> cit = CHARGES.entrySet().iterator();
        while (cit.hasNext()) {
            TrackedCharge ch = cit.next().getValue();
            if (tick - ch.lastTick > 6) {
                cit.remove();
                continue;
            }
            if (level != null && !mc.isPaused()) {
                emitChargeParticles(level, ch);
            }
        }

        BEAMS.removeIf(b -> tick - b.bornTick >= b.life);
        CONES.removeIf(c -> tick - c.bornTick >= c.life);

        Iterator<TrackedBurst> bit = BURSTS.iterator();
        while (bit.hasNext()) {
            TrackedBurst b = bit.next();
            if (tick - b.bornTick >= b.life) {
                bit.remove();
                continue;
            }
            if (level != null && !mc.isPaused() && b.lastTickParticle < tick) {
                b.lastTickParticle = tick;
                emitBurstTickParticles(level, b);
            }
        }
        if (GOJO_SELFTEST && !stDone && mc.player != null && level != null) {
            runSelfTest(mc);
        }
    }

    private static void runSelfTest(Minecraft mc) {
        if (mc.screen != null) mc.setScreen(null);
        var p = mc.player;
        if (p == null || !p.isAlive()) return;
        stTick++;
        // 隐藏 HUD 与聊天框，俯角朝向山体/地形，便于同时验证爱因斯坦背景扭曲与地面强光照亮
        if (stTick == 5) {
            mc.options.hideGui = true;
            p.setXRot(28f);
            p.setYRot(-20f);
        }
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle().normalize();
        Vec3 right = new Vec3(-look.z, 0, look.x);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 hand = eye.add(look.scale(0.85)).add(0, -0.22, 0).add(right.scale(0.30));

        // 1) 苍（tick 25..45 -> 42 截图）
        if (stTick >= 25 && stTick <= 45) {
            if (stTick == 25) clearVisualsKeepTick();
            Vec3 pos = eye.add(look.scale(9.0));
            GojoFx.receive(new Network.Effect(GojoFx.BLUE, p.getId(), pos, Vec3.ZERO, 2.2f, 6, 9001));
            if (stTick == 42) captureShot(mc, "gojo_iter_1_blue");
        }
        // 2) 赫（tick 55..75 -> 72 截图：近景清晰展示极小红矮星+旋转白斑+红拖尾+红电流）
        else if (stTick >= 55 && stTick <= 75) {
            if (stTick == 55) clearVisualsKeepTick();
            float f = (stTick - 55) / 18.0f;
            Vec3 pos = eye.add(look.scale(3.4)).add(right.scale(-2.1 + f * 2.4)).add(0, Math.sin(f * 3.0) * 0.16, 0);
            GojoFx.receive(new Network.Effect(GojoFx.RED, p.getId(), pos, pos.add(right), 1.0f, 6, 9002));
            if (stTick == 72) captureShot(mc, "gojo_iter_2_red");
        }
        // 3) 茈（tick 85..105 -> 102 截图）
        else if (stTick >= 85 && stTick <= 105) {
            if (stTick == 85) clearVisualsKeepTick();
            float f = (stTick - 85) / 18.0f;
            Vec3 pos = eye.add(look.scale(11.5)).add(right.scale(-2.4 + f * 2.7));
            GojoFx.receive(new Network.Effect(GojoFx.PURPLE, p.getId(), pos, pos.add(right), 2.8f, 6, 9003));
            if (stTick == 102) captureShot(mc, "gojo_iter_3_purple");
        }
        // 4) 赫·爆裂 1s 手上蓄力（tick 115..135 -> 132 截图）
        else if (stTick >= 115 && stTick <= 135) {
            if (stTick == 115) clearVisualsKeepTick();
            float prog = Mth.clamp((stTick - 115) / 20.0f, 0f, 1f);
            GojoFx.receive(new Network.Effect(GojoBranches.FX_BURST_CHARGE, p.getId(), hand, look, prog, 6, stTick - 115));
            if (stTick == 132) captureShot(mc, "gojo_iter_4_burst_charge");
        }
        // 5) 赫·爆裂 45 格圆锥斥力爆炸（tick 140 释放 -> 146 截图）
        else if (stTick == 140) {
            clearVisualsKeepTick();
            GojoFx.receive(new Network.Effect(GojoBranches.FX_BURST_BLAST, p.getId(), hand, look, 45.0f, 28, 35));
        } else if (stTick == 146) {
            captureShot(mc, "gojo_iter_5_burst_blast");
        } else if (stTick >= 158) {
            mc.options.hideGui = false;
            stDone = true;
            LogUtils.getLogger().info("[五条悟视觉自检] 5 张实机截图全部完成，自动退出客户端");
            mc.stop();
        }
    }

    private static void clearVisualsKeepTick() {
        ORBS.clear();
        CHARGES.clear();
        BEAMS.clear();
        BURSTS.clear();
        CONES.clear();
        cn.blockforge.generated.nnnnr1201forge2.GojoOpticsClient.clear();
    }

    private static void captureShot(Minecraft mc, String name) {
        try {
            new java.io.File(mc.gameDirectory, "screenshots").mkdirs();
            net.minecraft.client.Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), v -> {});
            LogUtils.getLogger().info("[五条悟视觉自检] 已截图 " + name + ".png");
        } catch (Throwable t) {
            LogUtils.getLogger().error("[五条悟视觉自检] 截图失败 " + name, t);
        }
    }

    // ------------------------------------------------------------ 事件入口（从 GojoFx 路由）

    /** 判断某条 Network.Effect 是否属于「苍 / 赫 / 茈 / 无限制茈 / 赫·爆裂」视觉重做范围。 */
    public static boolean handles(int kind) {
        return switch (kind) {
            case GojoFx.CHARGE, GojoFx.BEAM,
                 GojoFx.BLUE, GojoFx.BLUE_END,
                 GojoFx.RED, GojoFx.RED_END,
                 GojoFx.PURPLE, GojoFx.PURPLE_GATHER, GojoFx.PURPLE_GATHER_SPIN,
                 GojoFx.PURPLE_FORM, GojoFx.PURPLE_BURST, GojoFx.BIG_BANG,
                 GojoFx.PURPLE_CHARGE, GojoFx.PURPLE_TAP, GojoFx.PURPLE_TAP_BURST,
                 GojoFx.UNLIMITED,
                 GojoBranches.FX_BURST_CHARGE, GojoBranches.FX_BURST_BLAST -> true;
            default -> false;
        };
    }

    public static void receive(Network.Effect e) {
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        Vec3 at = e.position();
        long key = orbKey(e);

        switch (e.kind()) {
            // ======================== 1. 苍（Lapse: Blue） ========================
            case GojoFx.BLUE -> {
                float sz = Math.max(0.8f, e.size());
                boolean isNew = upsertOrb(key, OrbType.BLUE, at, Vec3.ZERO, sz);
                if (isNew && level != null) {
                    playLocal(level, at, SoundEvents.BEACON_ACTIVATE, 1.15f, 0.62f);
                    playLocal(level, at, SoundEvents.END_PORTAL_FRAME_FILL, 0.95f, 1.45f);
                    playLocal(level, at, SoundEvents.ENDERMAN_TELEPORT, 0.75f, 0.55f);
                }
            }
            case GojoFx.BLUE_END -> {
                ORBS.remove(key);
                float sz = Math.max(1.8f, e.size() > 0 ? e.size() : 3.2f);
                addBurst(new TrackedBurst(BurstType.BLUE_COLLAPSE, at, sz, 22, tick));
                if (level != null) {
                    playLocal(level, at, SoundEvents.AMETHYST_BLOCK_BREAK, 1.25f, 0.72f);
                    playLocal(level, at, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 0.90f, 1.25f);
                    spawnBlueCollapseBurst(level, at, sz);
                }
            }

            // ======================== 2. 赫（Reversal: Red） ========================
            case GojoFx.CHARGE -> {
                String ck = e.owner() + ":red_charge";
                TrackedCharge ch = CHARGES.get(ck);
                if (ch == null) {
                    ch = new TrackedCharge(ChargeType.RED_MAX, e.owner(), at, 0.55f, 0f, tick);
                    putCharge(ck, ch);
                } else {
                    ch.prevPos = ch.pos;
                    ch.pos = at;
                    ch.lastTick = tick;
                    ch.progress = Math.min(1.0f, (tick - ch.bornTick) / 60.0f);
                }
                if (level != null && tick - ch.lastSoundTick >= 8) {
                    ch.lastSoundTick = tick;
                    float pitch = 0.75f + ch.progress * 1.15f;
                    playLocal(level, at, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.65f, pitch);
                    playLocal(level, at, SoundEvents.BEACON_POWER_SELECT, 0.45f, 0.9f + ch.progress * 0.9f);
                }
            }
            case GojoFx.BEAM -> {
                CHARGES.remove(e.owner() + ":red_charge");
                Vec3 end = e.direction();
                Vec3 delta = end.subtract(at);
                double len = Math.min(160.0, delta.length());
                if (len >= 0.4) {
                    Vec3 dir = delta.normalize();
                    int life = Math.max(14, e.life() + 8);
                    float width = Math.max(0.28f, e.size());
                    if (BEAMS.size() >= MAX_BEAMS) BEAMS.remove(0);
                    BEAMS.add(new TrackedBeam(at, dir, len, width, life, tick));
                    if (level != null) {
                        playLocal(level, at, SoundEvents.GENERIC_EXPLODE, 1.45f, 0.85f);
                        playLocal(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.15f, 1.35f);
                        playLocal(level, at, SoundEvents.TRIDENT_THUNDER, 1.10f, 1.20f);
                        spawnRedBeamParticles(level, at, dir, len, width);
                    }
                }
            }
            case GojoFx.RED -> {
                Vec3 dir = e.direction().subtract(at);
                if (dir.lengthSqr() > 1e-6) dir = dir.normalize();
                boolean isNew = upsertOrb(key, OrbType.RED, at, dir, Math.max(0.75f, e.size()));
                if (isNew && level != null) {
                    playLocal(level, at, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.20f, 1.35f);
                    playLocal(level, at, SoundEvents.BLAZE_SHOOT, 1.15f, 0.65f);
                }
            }
            case GojoFx.RED_END -> {
                ORBS.remove(key);
                if (e.size() > 0.05f) {
                    float r = Math.max(2.5f, e.size() * 1.15f);
                    addBurst(new TrackedBurst(BurstType.RED_EXPLODE, at, r, 26, tick));
                    if (level != null) {
                        playLocal(level, at, SoundEvents.GENERIC_EXPLODE, 1.65f, 0.72f);
                        playLocal(level, at, SoundEvents.DRAGON_FIREBALL_EXPLODE, 1.30f, 1.10f);
                        playLocal(level, at, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.0f, 0.55f);
                    }
                }
            }
            case GojoBranches.FX_BURST_CHARGE -> {
                String ck = e.owner() + ":red_burst";
                float prog = Mth.clamp(e.size(), 0f, 1f);
                TrackedCharge ch = CHARGES.get(ck);
                if (ch == null) {
                    ch = new TrackedCharge(ChargeType.RED_BURST, e.owner(), at, 0.35f, prog, tick);
                    putCharge(ck, ch);
                } else {
                    ch.prevPos = ch.pos;
                    ch.pos = at;
                    ch.progress = prog;
                    ch.lastTick = tick;
                }
                if (level != null && tick - ch.lastSoundTick >= 6) {
                    ch.lastSoundTick = tick;
                    playLocal(level, at, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.68f, 0.95f + prog * 1.05f);
                    playLocal(level, at, SoundEvents.BEACON_POWER_SELECT, 0.45f, 1.10f + prog * 0.85f);
                }
            }
            case GojoBranches.FX_BURST_BLAST -> {
                CHARGES.remove(e.owner() + ":red_burst");
                Vec3 dir = e.direction().lengthSqr() < 1e-5 ? new Vec3(0, 0, 1) : e.direction().normalize();
                double range = Math.max(8.0, e.size());
                double halfAngle = e.seed() > 0 ? e.seed() : 35.0;
                int life = Math.max(24, e.life());
                if (CONES.size() >= MAX_CONES) CONES.remove(0);
                CONES.add(new TrackedConeBlast(at, dir, range, halfAngle, life, tick));
                if (mc.player != null && mc.player.position().distanceToSqr(at) < 52.0 * 52.0) {
                    Client.shake(10);
                }
                if (level != null) {
                    playLocal(level, at, SoundEvents.GENERIC_EXPLODE, 1.85f, 0.68f);
                    playLocal(level, at, SoundEvents.WARDEN_SONIC_BOOM, 1.65f, 0.82f);
                    playLocal(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.40f, 1.30f);
                }
            }

            // ======================== 3. 茈（Hollow: Purple） ========================
            case GojoFx.PURPLE_CHARGE -> {
                String ck = e.owner() + ":purple_tap_charge";
                float sz = Math.max(0.18f, e.size());
                TrackedCharge ch = CHARGES.get(ck);
                if (ch == null) {
                    ch = new TrackedCharge(ChargeType.PURPLE_TAP, e.owner(), at, sz, 0f, tick);
                    putCharge(ck, ch);
                    if (level != null) playLocal(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 0.85f, 1.55f);
                } else {
                    ch.prevPos = ch.pos;
                    ch.pos = at;
                    ch.size = sz;
                    ch.progress = Math.min(1f, sz);
                    ch.lastTick = tick;
                }
            }
            case GojoFx.PURPLE_TAP -> {
                CHARGES.remove(e.owner() + ":purple_tap_charge");
                Vec3 dir = e.direction().subtract(at);
                if (dir.lengthSqr() > 1e-6) dir = dir.normalize();
                boolean isNew = upsertOrb(key, OrbType.PURPLE_TAP, at, dir, Math.max(0.65f, e.size()));
                if (isNew && level != null) {
                    playLocal(level, at, SoundEvents.SHULKER_SHOOT, 1.05f, 0.55f);
                    playLocal(level, at, SoundEvents.AMETHYST_BLOCK_BREAK, 1.10f, 1.45f);
                }
            }
            case GojoFx.PURPLE_TAP_BURST -> {
                ORBS.remove(key);
                float r = Math.max(1.2f, e.size());
                addBurst(new TrackedBurst(BurstType.PURPLE_TAP_POP, at, r, 16, tick));
                if (level != null) {
                    playLocal(level, at, SoundEvents.FIREWORK_ROCKET_BLAST, 1.05f, 0.65f);
                    playLocal(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.10f, 0.85f);
                    spawnPurpleBurstParticles(level, at, r, 22);
                }
            }
            case GojoFx.PURPLE_GATHER -> {
                float t = Mth.clamp(e.seed() / 100.0f, 0f, 1f);
                String ck = e.owner() + ":purple_gather";
                TrackedCharge ch = CHARGES.get(ck);
                if (ch == null) {
                    ch = new TrackedCharge(ChargeType.PURPLE_GATHER, e.owner(), at, Math.max(1.5f, e.size()), t, tick);
                    putCharge(ck, ch);
                } else {
                    ch.prevPos = ch.pos;
                    ch.pos = at;
                    ch.size = Math.max(1.5f, e.size());
                    ch.progress = t;
                    ch.lastTick = tick;
                }
                if (level != null && tick - ch.lastSoundTick >= 12) {
                    ch.lastSoundTick = tick;
                    playLocal(level, at, SoundEvents.BEACON_AMBIENT, 0.90f, 0.7f + t * 0.9f);
                    playLocal(level, at, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.60f, 0.85f + t * 0.85f);
                }
            }
            case GojoFx.PURPLE_GATHER_SPIN -> {
                // 咏唱·茈（原无限制茈轮盘槽）：双星高速螺旋收拢 + 四层咏唱法阵
                float t = Mth.clamp(e.seed() / 100.0f, 0f, 1f);
                String ck = e.owner() + ":purple_gather_spin";
                TrackedCharge ch = CHARGES.get(ck);
                if (ch == null) {
                    ch = new TrackedCharge(ChargeType.PURPLE_GATHER_SPIN, e.owner(), at, Math.max(2.2f, e.size()), t, tick);
                    putCharge(ck, ch);
                } else {
                    ch.prevPos = ch.pos;
                    ch.pos = at;
                    ch.size = Math.max(2.2f, e.size());
                    ch.progress = t;
                    ch.lastTick = tick;
                }
                int stage = Math.min(4, 1 + (int) (t * 4.0f));
                if (stage > ch.chantStage && level != null) {
                    ch.chantStage = stage;
                    // 轻微晶体共鸣叠加，绝不盖过原有四句中文咏唱配音
                    playLocal(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65f, 0.75f + stage * 0.22f);
                }
            }
            case GojoFx.PURPLE_FORM -> {
                CHARGES.remove(e.owner() + ":purple_gather");
                CHARGES.remove(e.owner() + ":purple_gather_spin");
                boolean chant200 = e.size() >= 4.5f;
                float r = Math.max(2.5f, e.size() * (chant200 ? 1.45f : 1.15f));
                addBurst(new TrackedBurst(chant200 ? BurstType.PURPLE_FORM_200 : BurstType.PURPLE_FORM, at, r, chant200 ? 34 : 24, tick));
                if (level != null) {
                    playLocal(level, at, SoundEvents.END_PORTAL_SPAWN, chant200 ? 1.35f : 0.90f, chant200 ? 0.65f : 0.95f);
                    playLocal(level, at, SoundEvents.WARDEN_SONIC_BOOM, chant200 ? 1.55f : 1.05f, chant200 ? 0.55f : 0.80f);
                    spawnPurpleBurstParticles(level, at, r, chant200 ? 75 : 42);
                }
            }
            case GojoFx.PURPLE -> {
                Vec3 dir = e.direction().subtract(at);
                if (dir.lengthSqr() > 1e-6) dir = dir.normalize();
                float sz = Math.max(1.5f, e.size());
                OrbType type = sz >= 4.5f ? OrbType.PURPLE_CHANT_200 : OrbType.PURPLE_STD;
                boolean isNew = upsertOrb(key, type, at, dir, sz);
                if (isNew && level != null && type == OrbType.PURPLE_CHANT_200) {
                    playLocal(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.40f, 0.70f);
                }
            }
            case GojoFx.PURPLE_BURST -> {
                ORBS.remove(key);
                if (e.size() > 0.05f) {
                    float r = Math.max(2.5f, e.size() * 0.65f);
                    addBurst(new TrackedBurst(BurstType.PURPLE_HIT, at, r, 24, tick));
                    if (level != null) {
                        playLocal(level, at, SoundEvents.GENERIC_EXPLODE, 1.25f, 0.62f);
                        playLocal(level, at, SoundEvents.AMETHYST_BLOCK_BREAK, 1.15f, 0.60f);
                        spawnPurpleBurstParticles(level, at, r, 48);
                    }
                }
            }
            case GojoFx.BIG_BANG -> {
                ORBS.remove(key);
                float r = Math.max(6.0f, e.size() * 1.25f);
                addBurst(new TrackedBurst(BurstType.BIG_BANG, at, r, 54, tick));
                if (level != null) {
                    playLocal(level, at, SoundEvents.WARDEN_SONIC_BOOM, 1.75f, 0.50f);
                    playLocal(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.55f, 0.60f);
                    playLocal(level, at, SoundEvents.END_PORTAL_SPAWN, 1.20f, 0.75f);
                    spawnPurpleBurstParticles(level, at, r, 90);
                }
            }

            // ======================== 4. 无限制茈（Unlimited Hollow 全域核爆） ========================
            case GojoFx.UNLIMITED -> {
                float r = Math.min(48.0f, Math.max(14.0f, e.size()));
                addBurst(new TrackedBurst(BurstType.UNLIMITED_HOLLOW, at, r, 72, tick));
                if (level != null) {
                    // 震撼多层次核爆音效：空间撕裂 + 重低音冲击 + 虚空雷鸣
                    playLocal(level, at, SoundEvents.WARDEN_SONIC_BOOM, 2.8f, 0.42f);
                    playLocal(level, at, SoundEvents.END_PORTAL_SPAWN, 2.4f, 0.55f);
                    playLocal(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, 2.5f, 0.52f);
                    playLocal(level, at, SoundEvents.GENERIC_EXPLODE, 2.4f, 0.45f);
                    spawnUnlimitedInitialParticles(level, at, r);
                }
            }
            default -> {}
        }
    }

    private static boolean upsertOrb(long key, OrbType type, Vec3 pos, Vec3 dir, float size) {
        TrackedOrb orb = ORBS.get(key);
        if (orb == null || orb.type != type) {
            if (ORBS.size() >= MAX_ORBS) {
                var first = ORBS.keySet().iterator().next();
                ORBS.remove(first);
            }
            ORBS.put(key, new TrackedOrb(type, pos, dir, size, tick));
            return true;
        }
        orb.prevPos = orb.pos;
        orb.pos = pos;
        if (dir.lengthSqr() > 1e-6) orb.dir = dir;
        orb.size = size;
        orb.lastTick = tick;
        Vec3 last = orb.trail.peekLast();
        if (last == null || last.distanceToSqr(pos) > 0.02) {
            orb.trail.addLast(pos);
            int cap = switch (type) {
                case PURPLE_CHANT_200 -> 30;
                case PURPLE_STD -> 24;
                case BLUE -> 18;
                case RED -> 14;
                case PURPLE_TAP -> 12;
            };
            while (orb.trail.size() > cap) orb.trail.removeFirst();
        }
        return false;
    }

    private static void putCharge(String key, TrackedCharge ch) {
        if (CHARGES.size() >= MAX_CHARGES && !CHARGES.containsKey(key)) {
            CHARGES.remove(CHARGES.keySet().iterator().next());
        }
        CHARGES.put(key, ch);
    }

    private static void addBurst(TrackedBurst b) {
        if (BURSTS.size() >= MAX_BURSTS) BURSTS.remove(0);
        BURSTS.add(b);
    }

    private static long orbKey(Network.Effect e) {
        return ((long) e.owner() << 32) ^ (e.seed() & 0xFFFFFFFFL);
    }

    private static void playLocal(ClientLevel level, Vec3 at, SoundEvent sound, float vol, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, vol, pitch, false);
    }

    // ------------------------------------------------------------ 动态粒子与持续音效

    private static void emitOrbAmbientSound(ClientLevel level, TrackedOrb orb) {
        switch (orb.type) {
            case BLUE -> {
                if (tick - orb.lastAmbientSoundTick >= 16) {
                    orb.lastAmbientSoundTick = tick;
                    playLocal(level, orb.pos, SoundEvents.CONDUIT_AMBIENT_SHORT, 0.80f, 1.45f);
                }
            }
            case PURPLE_STD -> {
                if (tick - orb.lastAmbientSoundTick >= 10) {
                    orb.lastAmbientSoundTick = tick;
                    playLocal(level, orb.pos, SoundEvents.BEACON_AMBIENT, 0.95f, 0.55f);
                }
            }
            case PURPLE_CHANT_200 -> {
                if (tick - orb.lastAmbientSoundTick >= 8) {
                    orb.lastAmbientSoundTick = tick;
                    playLocal(level, orb.pos, SoundEvents.BEACON_AMBIENT, 1.35f, 0.45f);
                    playLocal(level, orb.pos, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.65f, 1.45f);
                }
            }
            default -> {}
        }
    }

    private static void emitOrbParticles(ClientLevel level, TrackedOrb orb) {
        var rnd = level.random;
        Vec3 c = orb.pos;
        double r = orb.size;
        switch (orb.type) {
            case BLUE -> {
                // 苍：少量高速内吸蓝白微电丝（主体表现交给 3D 跳动火焰球与环绕白细丝）
                for (int i = 0; i < 4; i++) {
                    Vec3 dir = randomUnit(rnd);
                    double dist = r * (1.35 + rnd.nextDouble() * 1.45);
                    Vec3 p = c.add(dir.scale(dist));
                    Vec3 vel = dir.scale(-0.24 - rnd.nextDouble() * 0.14);
                    level.addParticle(i == 0 ? ParticleTypes.ELECTRIC_SPARK : DUST_BLUE_CYAN, p.x, p.y, p.z, vel.x, vel.y, vel.z);
                }
            }
            case RED -> {
                // 赫：严格无跳动粒子！纯粹以极小红矮星 + 旋转白斑 + 红色拖尾 + 红色电流呈现
            }
            case PURPLE_TAP -> {
                for (int i = 0; i < 4; i++) {
                    Vec3 p = c.add(randomUnit(rnd).scale(r * 0.55));
                    level.addParticle(i == 0 ? ParticleTypes.END_ROD : DUST_PURPLE_NEON,
                        p.x, p.y, p.z, (rnd.nextDouble() - 0.5) * 0.08, (rnd.nextDouble() - 0.5) * 0.08, (rnd.nextDouble() - 0.5) * 0.08);
                }
            }
            case PURPLE_STD -> {
                // 茈：少量高速虚空星尘（去掉杂乱的龙息大颗粒）
                for (int i = 0; i < 4; i++) {
                    Vec3 dir = randomUnit(rnd);
                    Vec3 p = c.add(dir.scale(r * (0.95 + rnd.nextDouble() * 0.55)));
                    Vec3 vel = dir.scale(0.08);
                    level.addParticle(i == 0 ? ParticleTypes.END_ROD : DUST_PURPLE_NEON, p.x, p.y, p.z, vel.x, vel.y, vel.z);
                }
            }
            case PURPLE_CHANT_200 -> {
                // 200% 咏唱·茈：狂暴苍/赫/紫三色撕裂星云
                for (int i = 0; i < 18; i++) {
                    Vec3 dir = randomUnit(rnd);
                    Vec3 p = c.add(dir.scale(r * (0.65 + rnd.nextDouble() * 0.85)));
                    Vec3 vel = dir.scale(0.14 + rnd.nextDouble() * 0.10);
                    ParticleOptions opt = switch (i % 6) {
                        case 0 -> DUST_BLUE_CYAN;
                        case 1 -> DUST_RED_CRIMSON;
                        case 2 -> ParticleTypes.DRAGON_BREATH;
                        case 3 -> DUST_PURPLE_VOID;
                        case 4 -> DUST_PURPLE_NEON;
                        default -> ParticleTypes.END_ROD;
                    };
                    level.addParticle(opt, p.x, p.y, p.z, vel.x, vel.y, vel.z);
                }
            }
        }
    }

    private static void emitChargeParticles(ClientLevel level, TrackedCharge ch) {
        var rnd = level.random;
        Vec3 c = ch.pos;
        switch (ch.type) {
            case RED_MAX, RED_BURST -> {
                // 赫蓄力：无跳动粒子，依靠手中极小红矮星与缠绕红电流呈现高压凝聚
            }
            case PURPLE_TAP -> {
                for (int i = 0; i < 4; i++) {
                    Vec3 dir = randomUnit(rnd);
                    Vec3 p = c.add(dir.scale(0.6 + ch.size * 1.1));
                    Vec3 vel = dir.scale(-0.12);
                    level.addParticle(i == 0 ? ParticleTypes.END_ROD : DUST_PURPLE_NEON, p.x, p.y, p.z, vel.x, vel.y, vel.z);
                }
            }
            case PURPLE_GATHER -> {
                Vec3 side = cameraSideOf(c);
                double sep = Math.max(0.15, ch.size * (1.0 - ch.progress));
                Vec3 bluePos = c.add(side.scale(sep));
                Vec3 redPos = c.subtract(side.scale(sep));
                for (int i = 0; i < 4; i++) {
                    Vec3 bDir = randomUnit(rnd);
                    Vec3 rDir = randomUnit(rnd);
                    level.addParticle(DUST_BLUE_CYAN, bluePos.x + bDir.x * 1.4, bluePos.y + bDir.y * 1.4, bluePos.z + bDir.z * 1.4, -bDir.x * 0.14, -bDir.y * 0.14, -bDir.z * 0.14);
                    level.addParticle(DUST_RED_CRIMSON, redPos.x + rDir.x * 1.1, redPos.y + rDir.y * 1.1, redPos.z + rDir.z * 1.1, rDir.x * 0.08, rDir.y * 0.08, rDir.z * 0.08);
                }
                if (ch.progress > 0.35f) {
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, (rnd.nextDouble() - 0.5) * 0.2, (rnd.nextDouble() - 0.5) * 0.2, (rnd.nextDouble() - 0.5) * 0.2);
                }
            }
            case PURPLE_GATHER_SPIN -> {
                Vec3 side = cameraSideOf(c);
                double ang = ch.progress * Math.PI * 5.0;
                double rad = Math.max(0.18, ch.size * (1.0 - ch.progress)) + 0.16;
                Vec3 off = side.scale(Math.cos(ang) * rad).add(0, Math.sin(ang) * rad, 0);
                Vec3 bluePos = c.add(off);
                Vec3 redPos = c.subtract(off);
                for (int i = 0; i < 5; i++) {
                    level.addParticle(DUST_BLUE_CYAN, bluePos.x + (rnd.nextDouble() - 0.5) * 0.7, bluePos.y + (rnd.nextDouble() - 0.5) * 0.7, bluePos.z + (rnd.nextDouble() - 0.5) * 0.7, 0, 0.02, 0);
                    level.addParticle(DUST_RED_CRIMSON, redPos.x + (rnd.nextDouble() - 0.5) * 0.7, redPos.y + (rnd.nextDouble() - 0.5) * 0.7, redPos.z + (rnd.nextDouble() - 0.5) * 0.7, 0, 0.02, 0);
                }
                // 中心狂暴紫白融合粒子
                for (int i = 0; i < 3; i++) {
                    Vec3 d = randomUnit(rnd);
                    level.addParticle(i == 0 ? ParticleTypes.END_ROD : DUST_PURPLE_NEON, c.x + d.x * rad, c.y + d.y * rad, c.z + d.z * rad, -d.x * 0.16, -d.y * 0.16, -d.z * 0.16);
                }
            }
        }
    }

    private static void emitBurstTickParticles(ClientLevel level, TrackedBurst b) {
        if (b.type != BurstType.UNLIMITED_HOLLOW && b.type != BurstType.BIG_BANG) return;
        var rnd = level.random;
        float t = (float) (tick - b.bornTick) / Math.max(1, b.life);
        if (b.type == BurstType.UNLIMITED_HOLLOW) {
            if ((tick - b.bornTick) % 12 == 0 && t < 0.75f) {
                playLocal(level, b.pos, SoundEvents.BEACON_AMBIENT, 1.8f * (1f - t), 0.45f);
            }
            double curR = b.radius * Math.min(1.0, 0.15 + 0.85 * Math.sqrt(Math.max(0f, t)));
            int count = t < 0.12f ? 20 : 28;
            for (int i = 0; i < count; i++) {
                Vec3 dir = randomUnit(rnd);
                if (t < 0.12f) {
                    // 前 12%：极速倒吸进奇点
                    Vec3 p = b.pos.add(dir.scale(6.0 + rnd.nextDouble() * 14.0));
                    level.addParticle(i % 2 == 0 ? DUST_BLUE_CYAN : DUST_RED_CRIMSON, p.x, p.y, p.z, -dir.x * 0.85, -dir.y * 0.85, -dir.z * 0.85);
                } else {
                    // 穹顶表面与虚空余烬
                    Vec3 p = b.pos.add(dir.scale(curR * (0.72 + rnd.nextDouble() * 0.35)));
                    ParticleOptions opt = switch (i % 5) {
                        case 0 -> DUST_PURPLE_VOID;
                        case 1 -> DUST_PURPLE_NEON;
                        case 2 -> ParticleTypes.DRAGON_BREATH;
                        case 3 -> ParticleTypes.END_ROD;
                        default -> (rnd.nextBoolean() ? DUST_BLUE_CYAN : DUST_RED_CRIMSON);
                    };
                    level.addParticle(opt, p.x, p.y, p.z, dir.x * 0.22, dir.y * 0.22 + 0.05, dir.z * 0.22);
                }
            }
        } else if (b.type == BurstType.BIG_BANG && t < 0.65f) {
            double curR = b.radius * (0.3 + 0.85 * Math.sqrt(t));
            for (int i = 0; i < 12; i++) {
                Vec3 dir = randomUnit(rnd);
                Vec3 p = b.pos.add(dir.scale(curR));
                level.addParticle(i % 2 == 0 ? DUST_PURPLE_NEON : ParticleTypes.END_ROD, p.x, p.y, p.z, dir.x * 0.18, dir.y * 0.18, dir.z * 0.18);
            }
        }
    }

    private static void spawnBlueCollapseBurst(ClientLevel level, Vec3 at, float r) {
        var rnd = level.random;
        for (int i = 0; i < 36; i++) {
            Vec3 d = randomUnit(rnd);
            Vec3 p = at.add(d.scale(r * 0.25));
            level.addParticle(i % 3 == 0 ? ParticleTypes.END_ROD : DUST_BLUE_CYAN, p.x, p.y, p.z, d.x * 0.28, d.y * 0.28, d.z * 0.28);
        }
    }

    private static void spawnRedBeamParticles(ClientLevel level, Vec3 from, Vec3 dir, double len, float width) {
        var rnd = level.random;
        Vec3 u = perp(dir), v = dir.cross(u).normalize();
        int steps = Math.min(48, Math.max(8, (int) (len / 1.5)));
        for (int i = 0; i < steps; i++) {
            Vec3 c = from.add(dir.scale(len * (i / (double) steps)));
            for (int j = 0; j < 2; j++) {
                double a = rnd.nextDouble() * Math.PI * 2;
                Vec3 radial = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
                Vec3 p = c.add(radial.scale(width * 0.8));
                level.addParticle(j == 0 ? DUST_RED_CRIMSON : ParticleTypes.FLAME, p.x, p.y, p.z, radial.x * 0.35, radial.y * 0.35, radial.z * 0.35);
            }
        }
    }

    private static void spawnRedExplodeParticles(ClientLevel level, Vec3 at, float r) {
        var rnd = level.random;
        for (int i = 0; i < 64; i++) {
            Vec3 d = randomUnit(rnd);
            Vec3 p = at.add(d.scale(r * 0.18));
            double spd = 0.35 + rnd.nextDouble() * 0.45;
            ParticleOptions opt = switch (i % 4) {
                case 0 -> ParticleTypes.FLAME;
                case 1 -> DUST_RED_CRIMSON;
                case 2 -> DUST_RED_ORANGE;
                default -> ParticleTypes.END_ROD;
            };
            level.addParticle(opt, p.x, p.y, p.z, d.x * spd, d.y * spd, d.z * spd);
        }
    }

    private static void spawnPurpleBurstParticles(ClientLevel level, Vec3 at, float r, int count) {
        var rnd = level.random;
        for (int i = 0; i < count; i++) {
            Vec3 d = randomUnit(rnd);
            Vec3 p = at.add(d.scale(r * 0.25));
            double spd = 0.18 + rnd.nextDouble() * 0.32;
            ParticleOptions opt = switch (i % 4) {
                case 0 -> ParticleTypes.DRAGON_BREATH;
                case 1 -> DUST_PURPLE_VOID;
                case 2 -> DUST_PURPLE_NEON;
                default -> ParticleTypes.END_ROD;
            };
            level.addParticle(opt, p.x, p.y, p.z, d.x * spd, d.y * spd, d.z * spd);
        }
    }

    private static void spawnUnlimitedInitialParticles(ClientLevel level, Vec3 at, float r) {
        var rnd = level.random;
        for (int i = 0; i < 110; i++) {
            Vec3 d = randomUnit(rnd);
            Vec3 p = at.add(d.scale(2.5 + rnd.nextDouble() * 6.0));
            double spd = 0.55 + rnd.nextDouble() * 0.85;
            ParticleOptions opt = switch (i % 5) {
                case 0 -> DUST_PURPLE_VOID;
                case 1 -> DUST_PURPLE_NEON;
                case 2 -> DUST_BLUE_CYAN;
                case 3 -> DUST_RED_CRIMSON;
                default -> ParticleTypes.END_ROD;
            };
            level.addParticle(opt, p.x, p.y, p.z, d.x * spd, d.y * spd, d.z * spd);
        }
    }

    // ------------------------------------------------------------ 3D 渲染管线

    private static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (ORBS.isEmpty() && CHARGES.isEmpty() && BEAMS.isEmpty() && BURSTS.isEmpty() && CONES.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;

        float pt = e.getPartialTick();
        float time = (tick + pt) * 0.05f;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();

        boolean depth = GL30.glIsEnabled(GL30.GL_DEPTH_TEST);
        boolean blend = GL30.glIsEnabled(GL30.GL_BLEND);
        boolean cull = GL30.glIsEnabled(GL30.GL_CULL_FACE);
        boolean mask = GL30.glGetBoolean(GL30.GL_DEPTH_WRITEMASK);
        int srcRgb = GL30.glGetInteger(GL30.GL_BLEND_SRC_RGB);
        int dstRgb = GL30.glGetInteger(GL30.GL_BLEND_DST_RGB);
        int srcAlpha = GL30.glGetInteger(GL30.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL30.glGetInteger(GL30.GL_BLEND_DST_ALPHA);
        ShaderInstance prevShader = RenderSystem.getShader();

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        try {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
            );
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

            // Pass 1: 所有 3D 程序化球体（苍 / 赫 / 茈 / 无限制茈穹顶 / 蓄力双球）
            renderOrbsPass(ps, cam, pt, time);

            // Pass 2: 所有 3D 流动光束、拖尾缎带、螺旋光带、空间闪电弧、音爆环、咏唱法阵与放射光刃
            renderBeamsAndRibbonsPass(ps, cam, pt, time);
        } finally {
            ps.popPose();
            RenderSystem.depthMask(mask);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.setShader(() -> prevShader);
        }
    }

    // ---------- Pass 1: 3D 球体与爆炸球壳（gojo_limitless_orb） ----------

    private static void renderOrbsPass(PoseStack ps, Vec3 cam, float pt, float time) {
        // Sub-pass 1A: 苍 / 赫 / 茈 主体与蓄力球体 —— 100% 实心不透明 + 写入深度缓冲（彻底不透背景！）
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();

        // 1) 持续飞行/停留球体（完全不透明）
        for (TrackedOrb orb : ORBS.values()) {
            Vec3 pos = orb.prevPos.lerp(orb.pos, pt);
            double camDist = pos.distanceTo(cam);
            if (camDist > 160.0 || camDist < orb.size * 0.42) continue;

            switch (orb.type) {
                case BLUE -> {
                    // 苍：完全不透明的跳动蓝色火焰光球 + 硬边不透明外焰火舌层
                    float pulse = 1.0f + 0.07f * Mth.sin(time * 14.0f);
                    drawShaderSphere(ps, pos, orb.size * 0.78f * pulse, 0f, 0.0f, time, 1.0f, 22, 32);
                    RenderSystem.disableCull();
                    drawShaderSphere(ps, pos, orb.size * 1.06f * pulse, 0f, 0.85f, time * 1.35f, 1.0f, 22, 30);
                    RenderSystem.enableCull();
                }
                case RED -> {
                    // 赫：100% 不透明极小红矮星（深红高密球体 + 清晰不断旋转的纯白斑纹）
                    float dwarfR = Mth.clamp(orb.size * 0.30f, 0.16f, 0.36f);
                    drawShaderSphere(ps, pos, dwarfR, 1f, 0f, time, 1.0f, 24, 32);
                }
                case PURPLE_TAP -> {
                    drawShaderSphere(ps, pos, orb.size * 0.68f, 2f, 0.0f, time * 1.3f, 1.0f, 18, 26);
                }
                case PURPLE_STD -> {
                    // 茈：完全不透明苍赫结合球体（旋转白斑+跳动紫焰实体 + 硬边不透明外焰火舌）
                    float pulse = 1.0f + 0.06f * Mth.sin(time * 12.0f);
                    drawShaderSphere(ps, pos, orb.size * 0.82f * pulse, 2f, 0.0f, time * 1.2f, 1.0f, 24, 32);
                    RenderSystem.disableCull();
                    drawShaderSphere(ps, pos, orb.size * 1.08f * pulse, 2f, 0.85f, time * 1.45f, 1.0f, 22, 30);
                    RenderSystem.enableCull();
                }
                case PURPLE_CHANT_200 -> {
                    float pulse = 1.0f + 0.07f * Mth.sin(time * 13.0f);
                    drawShaderSphere(ps, pos, orb.size * 0.88f * pulse, 2f, 0.0f, time * 1.35f, 1.0f, 24, 34);
                    RenderSystem.disableCull();
                    drawShaderSphere(ps, pos, orb.size * 1.18f * pulse, 2f, 0.85f, time * 1.55f, 1.0f, 22, 30);
                    RenderSystem.enableCull();
                }
            }
        }

        // 2) 蓄力阶段 3D 球体（完全不透明）
        for (TrackedCharge ch : CHARGES.values()) {
            Vec3 pos = ch.prevPos.lerp(ch.pos, pt);
            if (pos.distanceToSqr(cam) > 128.0 * 128.0) continue;
            switch (ch.type) {
                case RED_MAX, RED_BURST -> {
                    // 手上极小红矮星（100% 不透明，白斑清晰旋转）
                    float r = 0.09f + 0.13f * ch.progress;
                    drawShaderSphere(ps, pos, r, 1f, ch.progress, time * (1.8f + ch.progress * 1.4f), 1.0f, 22, 30);
                }
                case PURPLE_TAP -> {
                    float r = Math.max(0.16f, ch.size * 0.55f);
                    drawShaderSphere(ps, pos, r, 2f, 0.0f, time * 1.4f, 1.0f, 16, 22);
                }
                case PURPLE_GATHER -> {
                    Vec3 side = cameraSideOf(pos);
                    double sep = Math.max(0.14, ch.size * (1.0 - ch.progress));
                    float scale = 0.85f + 0.35f * ch.progress;
                    drawShaderSphere(ps, pos.add(side.scale(sep)), 0.82f * scale, 0f, 0.0f, time * 1.4f, 1.0f, 18, 24);
                    drawShaderSphere(ps, pos.subtract(side.scale(sep)), 0.34f * scale, 1f, ch.progress, time * 1.8f, 1.0f, 18, 24);
                    if (ch.progress > 0.65f) {
                        float merge = (ch.progress - 0.65f) / 0.35f;
                        drawShaderSphere(ps, pos, 1.15f * merge, 2f, 0.0f, time * 2.0f, 1.0f, 18, 24);
                    }
                }
                case PURPLE_GATHER_SPIN -> {
                    Vec3 side = cameraSideOf(pos);
                    double ang = ch.progress * Math.PI * 5.0 + time * 0.8;
                    double rad = Math.max(0.18, ch.size * (1.0 - ch.progress)) + 0.16;
                    Vec3 off = side.scale(Math.cos(ang) * rad).add(0, Math.sin(ang) * rad, 0);
                    float scale = 1.05f + 0.45f * ch.progress;
                    drawShaderSphere(ps, pos.add(off), 0.90f * scale, 0f, 0.0f, time * 1.8f, 1.0f, 18, 24);
                    drawShaderSphere(ps, pos.subtract(off), 0.38f * scale, 1f, ch.progress, time * 2.2f, 1.0f, 18, 24);
                    if (ch.progress > 0.30f) {
                        float merge = (ch.progress - 0.30f) / 0.70f;
                        drawShaderSphere(ps, pos, 1.65f * merge, 2f, 0.0f, time * 2.2f, 1.0f, 18, 26);
                    }
                }
            }
        }

        // Sub-pass 1B: 爆发膨胀冲击球壳恢复半透明混合 + 关闭深度写入
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
        );

        // 3) 爆发与无限制茈 3D 球壳
        for (TrackedBurst b : BURSTS) {
            float t = (tick - b.bornTick + pt) / Math.max(1f, b.life);
            if (t < 0f || t >= 1f) continue;
            double camDist = b.pos.distanceTo(cam);

            switch (b.type) {
                case BLUE_COLLAPSE -> {
                    float r = t < 0.25f ? b.radius * (0.55f * (1f - t / 0.25f) + 0.12f)
                        : b.radius * (0.12f + 1.05f * (float) Math.sqrt((t - 0.25f) / 0.75f));
                    float a = (float) Math.pow(1f - t, 1.4);
                    drawShaderSphere(ps, b.pos, r, 0f, t, time * 1.8f, 0.72f * a, 14, 20);
                }
                case RED_EXPLODE -> {
                    float fade = (float) Math.pow(1f - t, 1.5);
                    float r1 = b.radius * (0.18f + 0.95f * (float) Math.sqrt(t));
                    float r2 = b.radius * (0.12f + 0.68f * (float) Math.sqrt(t));
                    drawShaderSphere(ps, b.pos, r1, 1f, t, time * 2.0f, 0.80f * fade, 16, 24);
                    drawShaderSphere(ps, b.pos, r2, 1f, t, -time * 1.4f, 0.55f * fade, 14, 20);
                }
                case PURPLE_FORM, PURPLE_FORM_200 -> {
                    boolean big = b.type == BurstType.PURPLE_FORM_200;
                    float fade = (float) Math.pow(1f - t, 1.5);
                    float r = b.radius * (0.28f + 0.95f * (float) Math.sqrt(t));
                    drawShaderSphere(ps, b.pos, r, big ? 3f : 2f, t, time * 2.0f, (big ? 0.90f : 0.75f) * fade, 16, 24);
                }
                case PURPLE_TAP_POP -> {
                    float fade = (float) Math.pow(1f - t, 1.6);
                    drawShaderSphere(ps, b.pos, b.radius * (0.25f + 0.9f * t), 2f, t, time * 2.0f, 0.78f * fade, 12, 16);
                }
                case PURPLE_HIT -> {
                    float fade = (float) Math.pow(1f - t, 1.6);
                    drawShaderSphere(ps, b.pos, b.radius * (0.22f + 0.95f * (float) Math.sqrt(t)), 2f, t, time * 1.6f, 0.72f * fade, 16, 22);
                }
                case BIG_BANG -> {
                    float fade = (float) Math.pow(1f - t, 1.35);
                    float insideMul = camDist < b.radius * 0.5 ? 0.52f : 1.0f;
                    drawShaderSphere(ps, b.pos, b.radius * (0.22f + 1.10f * (float) Math.sqrt(t)), 3f, t, time * 1.8f, 0.85f * fade * insideMul, 18, 26);
                    drawShaderSphere(ps, b.pos, b.radius * (0.16f + 0.78f * (float) Math.sqrt(t)), 2f, t, -time * 1.4f, 0.65f * fade * insideMul, 16, 22);
                }
                case UNLIMITED_HOLLOW -> {
                    // 无限制茈（全向空间抹除穹顶）—— 三层同心立体巨型球壳
                    float insideMul = camDist < b.radius * 0.45 ? 0.42f : 1.0f;
                    if (t < 0.12f) {
                        // 0~12%：极亮白热奇点收缩压缩
                        float k = t / 0.12f;
                        float r = b.radius * (0.24f * (1f - k * 0.65f) + 0.06f);
                        drawShaderSphere(ps, b.pos, r, 3f, 0.0f, time * 3.0f, 0.98f * insideMul, 18, 28);
                    } else {
                        // 12~100%：三层宏伟立体空间抹除穹顶迅速膨胀并渐隐为星海余烬
                        float u = (t - 0.12f) / 0.88f;
                        float expand = (float) Math.pow(u, 0.42);
                        float fade = u < 0.68f ? 1.0f : (1.0f - (u - 0.68f) / 0.32f);
                        fade = (float) Math.pow(Mth.clamp(fade, 0f, 1f), 1.35);

                        float rOuter = b.radius * (0.14f + 0.92f * expand);
                        float rMid = b.radius * (0.10f + 0.72f * expand);
                        float rInner = b.radius * (0.08f + 0.44f * expand);

                        drawShaderSphere(ps, b.pos, rOuter, 3f, u, time * 1.5f, 0.76f * fade * insideMul, 22, 34);
                        drawShaderSphere(ps, b.pos, rMid, 2f, u, -time * 1.1f, 0.62f * fade * insideMul, 20, 30);
                        drawShaderSphere(ps, b.pos, rInner, 3f, Math.min(0.2f, u), time * 2.2f, 0.55f * fade * insideMul, 16, 24);
                    }
                }
            }
        }
    }

    private static void drawShaderSphere(PoseStack ps, Vec3 center, float radius, float mode, float progress, float time, float alpha, int stacks, int slices) {
        if (radius <= 0.02f || alpha <= 0.01f) return;
        ShaderInstance shader = orbShader;
        boolean custom = shader != null && !shaderWarned;
        if (custom) {
            RenderSystem.setShader(() -> shader);
            var uTime = shader.getUniform("EffectTime");
            if (uTime != null) uTime.set(time);
            var uMode = shader.getUniform("EffectMode");
            if (uMode != null) uMode.set(mode);
            var uProg = shader.getUniform("EffectProgress");
            if (uProg != null) uProg.set(progress);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
        }

        ps.pushPose();
        ps.translate(center.x, center.y, center.z);
        Matrix4f mat = ps.last().pose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, custom ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR);

        int fallbackRgb = mode < 0.5f ? 0x2EA6FF : (mode < 1.5f ? 0xFF3628 : 0xB45CFF);
        float fr = ((fallbackRgb >> 16) & 255) / 255f;
        float fg = ((fallbackRgb >> 8) & 255) / 255f;
        float fb = (fallbackRgb & 255) / 255f;

        for (int i = 0; i < stacks; i++) {
            float v0 = (float) i / stacks;
            float v1 = (float) (i + 1) / stacks;
            double phi0 = Math.PI * (v0 - 0.5);
            double phi1 = Math.PI * (v1 - 0.5);
            float y0 = (float) Math.sin(phi0), y1 = (float) Math.sin(phi1);
            float c0 = (float) Math.cos(phi0), c1 = (float) Math.cos(phi1);

            for (int j = 0; j < slices; j++) {
                float u0 = (float) j / slices;
                float u1 = (float) (j + 1) / slices;
                double th0 = Math.PI * 2.0 * u0;
                double th1 = Math.PI * 2.0 * u1;

                float nx00 = (float) Math.cos(th0) * c0, nz00 = (float) Math.sin(th0) * c0;
                float nx10 = (float) Math.cos(th1) * c0, nz10 = (float) Math.sin(th1) * c0;
                float nx01 = (float) Math.cos(th0) * c1, nz01 = (float) Math.sin(th0) * c1;
                float nx11 = (float) Math.cos(th1) * c1, nz11 = (float) Math.sin(th1) * c1;

                sphereVertex(buf, mat, nx00, y0, nz00, radius, u0, v0, alpha, custom, fr, fg, fb);
                sphereVertex(buf, mat, nx01, y1, nz01, radius, u0, v1, alpha, custom, fr, fg, fb);
                sphereVertex(buf, mat, nx11, y1, nz11, radius, u1, v1, alpha, custom, fr, fg, fb);

                sphereVertex(buf, mat, nx00, y0, nz00, radius, u0, v0, alpha, custom, fr, fg, fb);
                sphereVertex(buf, mat, nx11, y1, nz11, radius, u1, v1, alpha, custom, fr, fg, fb);
                sphereVertex(buf, mat, nx10, y0, nz10, radius, u1, v0, alpha, custom, fr, fg, fb);
            }
        }
        BufferUploader.drawWithShader(buf.end());
        ps.popPose();
    }

    private static void sphereVertex(BufferBuilder buf, Matrix4f mat, float nx, float ny, float nz, float r, float u, float v, float a, boolean custom, float fr, float fg, float fb) {
        if (custom) {
            buf.vertex(mat, nx * r, ny * r, nz * r)
                .color(nx * 0.5f + 0.5f, ny * 0.5f + 0.5f, nz * 0.5f + 0.5f, a)
                .uv(u, v)
                .endVertex();
        } else {
            buf.vertex(mat, nx * r, ny * r, nz * r)
                .color(fr, fg, fb, a * 0.45f)
                .endVertex();
        }
    }

    // ---------- Pass 2: 光束 / 螺旋缎带 / 闪电弧 / 音爆环 / 咏唱法阵 / 放射光刃 ----------

    private static void renderBeamsAndRibbonsPass(PoseStack ps, Vec3 cam, float pt, float time) {
        ShaderInstance shader = beamShader;
        boolean custom = shader != null && !shaderWarned;
        if (custom) {
            RenderSystem.setShader(() -> shader);
            var uTime = shader.getUniform("EffectTime");
            if (uTime != null) uTime.set(time);
            var uMode = shader.getUniform("EffectMode");
            if (uMode != null) uMode.set(1.0f);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
        }

        Matrix4f mat = ps.last().pose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, custom ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR);

        // 1) 活跃球体附属环 / 螺旋带 / 裂纹 / 拖尾
        for (TrackedOrb orb : ORBS.values()) {
            Vec3 pos = orb.prevPos.lerp(orb.pos, pt);
            if (pos.distanceToSqr(cam) > 160.0 * 160.0) continue;
            switch (orb.type) {
                case BLUE -> {
                    // 苍：去掉人工宽环，改为 12 条细小纯白丝线环绕 + 跳动青白火舌丝 + 蓝白拖尾
                    drawFineWhiteFilaments(buf, mat, pos, cam, orb.size, time, 12, 0xF5FCFF, 0x8CEAFF, 0.92f, custom);
                    drawFlameWisps(buf, mat, pos, cam, orb.size, time, 7, 0x35C8FF, 0xE8FAFF, 0.85f, custom);
                    drawTrailRibbon(buf, mat, orb.trail, cam, orb.size * 0.34, 0x26A8FF, 0.72f, custom);
                }
                case RED -> {
                    // 赫：极小红矮星周围多层猩红彗星拖尾 + 轻盈交叉绯红炫光翼（绝不遮挡球体白斑）+ 紧缠猩红电流
                    float dwarfR = Mth.clamp(orb.size * 0.30f, 0.15f, 0.36f);
                    drawTrailRibbon(buf, mat, orb.trail, cam, dwarfR * 1.25, 0xB8060A, 0.92f, custom);
                    drawTrailRibbon(buf, mat, orb.trail, cam, dwarfR * 0.62, 0xFF1C10, 0.95f, custom);
                    drawTrailRibbon(buf, mat, orb.trail, cam, dwarfR * 0.18, 0xFFD8D0, 0.85f, custom);
                    drawRedCrossFlare(buf, mat, pos, cam, dwarfR, time, 0.52f, custom);
                    drawRedLightningWrap(buf, mat, pos, orb.trail, cam, dwarfR, time, 7, custom);
                }
                case PURPLE_TAP -> {
                    drawFineWhiteFilaments(buf, mat, pos, cam, orb.size, time * 1.3f, 6, 0xFAF0FF, 0xD278FF, 0.88f, custom);
                    drawOutwardLightningBolts(buf, mat, pos, cam, orb.size * 1.35, time * 1.4f, 4, 0xE6A0FF, 0xFFF5FF, 0.86f, custom);
                    drawTrailRibbon(buf, mat, orb.trail, cam, orb.size * 0.34, 0xB85EFF, 0.85f, custom);
                }
                case PURPLE_STD -> {
                    // 茈：苍与赫的视觉结合 —— 环绕白/淡紫细丝（苍）+ 紫白火焰丝 + 狂暴外射紫白闪电（赫）+ 多层紫红彗星拖尾
                    drawFineWhiteFilaments(buf, mat, pos, cam, orb.size, time * 1.15f, 10, 0xFAF0FF, 0x90E2FF, 0.90f, custom);
                    drawFlameWisps(buf, mat, pos, cam, orb.size * 1.05, time * 1.1f, 6, 0xB842FF, 0xFF98F2, 0.82f, custom);
                    drawOutwardLightningBolts(buf, mat, pos, cam, orb.size * 1.95, time * 1.25f, 9, 0xD468FF, 0xFFF8FF, 0.94f, custom);
                    drawTrailRibbon(buf, mat, orb.trail, cam, orb.size * 0.50, 0x7A22E8, 0.86f, custom);
                    drawTrailRibbon(buf, mat, orb.trail, cam, orb.size * 0.22, 0xFFF2FF, 0.90f, custom);
                }
                case PURPLE_CHANT_200 -> {
                    // 200% 咏唱·茈：密集环绕细白丝 + 狂暴苍/赫/紫撕裂外射巨闪电 + 双层耀眼彗星拖尾
                    drawFineWhiteFilaments(buf, mat, pos, cam, orb.size * 1.05, time * 1.35f, 14, 0xFFFFFF, 0x78E0FF, 0.94f, custom);
                    drawFlameWisps(buf, mat, pos, cam, orb.size * 1.15, time * 1.3f, 8, 0xC84EFF, 0xFF68B8, 0.86f, custom);
                    drawOutwardLightningBolts(buf, mat, pos, cam, orb.size * 2.25, time * 1.45f, 14, 0xE288FF, 0xFFFFFF, 0.96f, custom);
                    drawTrailRibbon(buf, mat, orb.trail, cam, orb.size * 0.62, 0x9834FF, 0.92f, custom);
                    drawTrailRibbon(buf, mat, orb.trail, cam, orb.size * 0.28, 0xFFF6FF, 0.94f, custom);
                }
            }
        }

        // 2) 蓄力阶段附属光丝 / 闪电 / 咏唱法阵
        for (TrackedCharge ch : CHARGES.values()) {
            Vec3 pos = ch.prevPos.lerp(ch.pos, pt);
            if (pos.distanceToSqr(cam) > 128.0 * 128.0) continue;
            switch (ch.type) {
                case RED_MAX, RED_BURST -> {
                    // 手中极小红矮星蓄力：紧缠猩红电流 + 轻盈交叉红翼 + 高压内聚红线（清晰可见手中红矮星白斑旋转）
                    float dwarfR = 0.09f + 0.13f * ch.progress;
                    drawRedCrossFlare(buf, mat, pos, cam, dwarfR * (1.05f + 0.45f * ch.progress), time * 1.6f, 0.42f + 0.18f * ch.progress, custom);
                    drawRedLightningWrap(buf, mat, pos, null, cam, dwarfR * (1.05f + 0.35f * ch.progress), time * 1.8f, 6 + (int) (ch.progress * 3), custom);
                    drawInwardCracks(buf, mat, pos, cam, 0.55 + 0.45 * ch.progress, time * 2.2f, 6, 0xE6140C, 0.72f, custom);
                }
                case PURPLE_TAP -> {
                    drawFineWhiteFilaments(buf, mat, pos, cam, 0.30 + ch.size * 0.55, time * 1.8f, 6, 0xFAF0FF, 0xD278FF, 0.88f, custom);
                }
                case PURPLE_GATHER -> {
                    Vec3 side = cameraSideOf(pos);
                    double sep = Math.max(0.14, ch.size * (1.0 - ch.progress));
                    Vec3 bPos = pos.add(side.scale(sep));
                    Vec3 rPos = pos.subtract(side.scale(sep));
                    // 苍赫对撞间滋生紫白闪电弧
                    int arcs = 3 + (int) (ch.progress * 5);
                    for (int i = 0; i < arcs; i++) {
                        drawLightningSegment(buf, mat, bPos, rPos, cam, 0.09 + 0.06 * ch.progress, 0.35 * (1.15 - ch.progress * 0.5),
                            (i % 2 == 0) ? 0xD280FF : 0xFFFFFF, 0.88f, (int) (tick / 2) + i * 31, custom);
                    }
                    drawTiltedRing(buf, mat, pos, 0.6 + sep * 0.85, 0.09, time * 2.8, 0.4, 0.3, 0xB55CFF, 0.65f * ch.progress + 0.25f, 32, custom);
                }
                case PURPLE_GATHER_SPIN -> {
                    Vec3 side = cameraSideOf(pos);
                    double ang = ch.progress * Math.PI * 5.0 + time * 0.8;
                    double rad = Math.max(0.18, ch.size * (1.0 - ch.progress)) + 0.16;
                    Vec3 off = side.scale(Math.cos(ang) * rad).add(0, Math.sin(ang) * rad, 0);
                    Vec3 bPos = pos.add(off);
                    Vec3 rPos = pos.subtract(off);

                    // 苍赫双星拖出的青/红立体螺旋光轨
                    drawSpinWake(buf, mat, pos, side, cam, ang, rad, 1.0, 0x38BFFF, 0.90f, custom);
                    drawSpinWake(buf, mat, pos, side, cam, ang + Math.PI, rad, 1.0, 0xFF3842, 0.90f, custom);

                    // 随四句咏唱逐层点亮的神圣咏唱法阵光环（最多 4 圈）
                    int rings = Math.min(4, 1 + (int) (ch.progress * 4.0f));
                    for (int r = 0; r < rings; r++) {
                        double ringR = (1.6 + r * 0.95) * (1.15 - ch.progress * 0.25);
                        int col = switch (r) {
                            case 0 -> 0x42C8FF;
                            case 1 -> 0xFF4555;
                            case 2 -> 0xC86BFF;
                            default -> 0xFFF4D0;
                        };
                        drawTiltedRing(buf, mat, pos, ringR, 0.11, time * (r % 2 == 0 ? 2.4 : -2.1) + r, 0.35 * (r - 1.5), 0.28 * r, col, 0.82f, 36, custom);
                    }

                    // 双星间狂暴融合闪电
                    for (int i = 0; i < 6; i++) {
                        drawLightningSegment(buf, mat, bPos, rPos, cam, 0.12, 0.55,
                            i % 3 == 0 ? 0xFFF4FF : (i % 2 == 0 ? 0xC66BFF : 0x4AC8FF), 0.92f, (int) (tick / 2) + i * 19, custom);
                    }
                }
            }
        }

        // 3) 赫·最大功率 3D 立体激光柱 + 音爆环 + 螺旋电弧
        for (TrackedBeam bm : BEAMS) {
            float age = tick - bm.bornTick + pt;
            float t = age / Math.max(1f, bm.life);
            if (t < 0f || t >= 1f) continue;
            float k = (float) Math.pow(1f - t, 1.25);
            Vec3 dir = bm.dir;
            Vec3 u = perp(dir), v = dir.cross(u).normalize();
            double coreR = bm.width * (0.65 + 0.35 * k);
            double sheathR = bm.width * (1.85 + 0.75 * t);

            // 白炽核心圆柱 + 猩红外鞘圆柱
            drawCylinder(buf, mat, bm.from, dir, u, v, bm.length, coreR, 0xFFF8F0, 0.96f * k, 12, custom);
            drawCylinder(buf, mat, bm.from, dir, u, v, bm.length, sheathR, 0xFF2818, 0.62f * k, 14, custom);

            // 沿轴每 2.2 格一组向外膨胀的音爆环
            for (double d = 2.0; d < bm.length; d += 2.2) {
                double endFade = Math.min(1.0, Math.min(d, bm.length - d) / 2.5);
                float a = (float) (0.85 * k * endFade);
                if (a < 0.04f) continue;
                Vec3 c = bm.from.add(dir.scale(d));
                double ringR = sheathR * (1.15 + t * 1.45);
                drawOrientedRing(buf, mat, c, u, v, ringR, bm.width * 0.45, 0xFFFFFF, a, 24, custom);
                drawOrientedRing(buf, mat, c, u, v, ringR * 1.18, bm.width * 0.32, 0xFF4B2B, a * 0.75f, 24, custom);
            }

            // 4 条沿光束螺旋缠绕的炽红-白电弧带
            for (int s = 0; s < 4; s++) {
                drawBeamHelix(buf, mat, bm.from, dir, u, v, cam, bm.length, sheathR * 1.12, bm.width * 0.24, time * 5.0 + s * Math.PI * 0.5,
                    s % 2 == 0 ? 0xFFE8D8 : 0xFF3A22, 0.80f * k, custom);
            }
        }

        // 4) 爆发 / 消散 / BIG_BANG / 无限制茈 冲击环、光柱与巨型闪电弧
        for (TrackedBurst b : BURSTS) {
            float t = (tick - b.bornTick + pt) / Math.max(1f, b.life);
            if (t < 0f || t >= 1f) continue;
            float fade = (float) Math.pow(1f - t, 1.45);

            switch (b.type) {
                case BLUE_COLLAPSE -> {
                    double r = b.radius * (0.2 + 1.15 * Math.sqrt(t));
                    drawTiltedRing(buf, mat, b.pos, r, b.radius * 0.14, time * 1.5, 0.3, 0.2, 0x4ED8FF, 0.85f * fade, 36, custom);
                }
                case RED_EXPLODE -> {
                    double r = b.radius * (0.2 + 1.35 * Math.sqrt(t));
                    drawTiltedRing(buf, mat, b.pos, r, b.radius * 0.18, time, 0.15, 0.1, 0xFF3A22, 0.90f * fade, 40, custom);
                    drawTiltedRing(buf, mat, b.pos, r * 0.85, b.radius * 0.12, -time * 1.2, 1.1, 0.5, 0xFFF0E0, 0.82f * fade, 36, custom);
                }
                case PURPLE_FORM, PURPLE_FORM_200 -> {
                    boolean big = b.type == BurstType.PURPLE_FORM_200;
                    double r = b.radius * (0.25 + 1.45 * Math.sqrt(t));
                    drawTiltedRing(buf, mat, b.pos, r, b.radius * 0.16, time * 1.8, 0.25, 0.35, 0xD278FF, 0.90f * fade, 40, custom);
                    drawTiltedRing(buf, mat, b.pos, r * 0.88, b.radius * 0.11, -time * 1.5, -0.95, 0.45, 0xFFFFFF, 0.85f * fade, 36, custom);
                    if (big) {
                        drawRadialBeams(buf, mat, b.pos, cam, b.radius * 0.2, b.radius * (0.6 + 2.0 * t), b.radius * 0.08, 12, time, 0xF0D0FF, 0.88f * fade, custom);
                    }
                }
                case PURPLE_TAP_POP -> {
                    double r = b.radius * (0.25 + 1.25 * t);
                    drawTiltedRing(buf, mat, b.pos, r, b.radius * 0.15, time * 2.0, 0.4, 0.3, 0xD682FF, 0.88f * fade, 28, custom);
                }
                case PURPLE_HIT -> {
                    double r = b.radius * (0.25 + 1.3 * Math.sqrt(t));
                    drawTiltedRing(buf, mat, b.pos, r, b.radius * 0.15, time, 0.2, 0.1, 0xC068FF, 0.85f * fade, 36, custom);
                    drawTiltedRing(buf, mat, b.pos, r * 0.78, b.radius * 0.10, -time * 1.2, 0.9, 0.4, 0xFFFFFF, 0.72f * fade, 32, custom);
                }
                case BIG_BANG -> {
                    double r = b.radius * (0.3 + 1.55 * Math.sqrt(t));
                    drawTiltedRing(buf, mat, b.pos, r, b.radius * 0.16, time * 0.8, 0.15, 0.2, 0xC672FF, 0.92f * fade, 44, custom);
                    drawTiltedRing(buf, mat, b.pos, r * 0.86, b.radius * 0.12, -time * 0.9, 1.15, -0.35, 0xFFE8B8, 0.82f * fade, 40, custom);
                    if (t < 0.65f) {
                        float rk = 1f - t / 0.65f;
                        drawRadialBeams(buf, mat, b.pos, cam, b.radius * 0.25, b.radius * (0.4 + 2.1 * t), b.radius * 0.075, 24, time * 0.6f, 0xFFF0D8, 0.90f * rk, custom);
                    }
                    if (t > 0.32f) {
                        float k2 = (t - 0.32f) / 0.68f;
                        drawTiltedRing(buf, mat, b.pos, b.radius * (1.2 + 1.3 * k2), b.radius * 0.10, time, 0.05, 0.05, 0x8CC4FF, 0.78f * (1f - k2), 44, custom);
                    }
                }
                case UNLIMITED_HOLLOW -> {
                    // 无限制茈（全向空间抹除核爆）：苍赫双环对冲 → 巨型地平线冲击环 + 32 道放射光柱 + 12 条苍/赫/紫撕裂巨电弧
                    if (t < 0.12f) {
                        float k = t / 0.12f;
                        double r = b.radius * (0.35 * (1f - k) + 0.08);
                        drawTiltedRing(buf, mat, b.pos, r, b.radius * 0.06, time * 4.5, 0.45, 0.2, 0x2AB8FF, 0.95f, 40, custom);
                        drawTiltedRing(buf, mat, b.pos, r, b.radius * 0.06, -time * 4.5, -0.45, -0.2, 0xFF2838, 0.95f, 40, custom);
                    } else {
                        float u = (t - 0.12f) / 0.88f;
                        float expand = (float) Math.pow(u, 0.44);
                        float uFade = (float) Math.pow(Mth.clamp(1f - Math.max(0f, (u - 0.55f) / 0.45f), 0f, 1f), 1.3);

                        // 双道倾斜地平线巨环扫过整个 48 格战场
                        double rHoriz = b.radius * (0.20 + 1.18 * expand);
                        drawTiltedRing(buf, mat, b.pos, rHoriz, b.radius * 0.10, time * 0.5, 0.12, 0.08, 0xD280FF, 0.95f * uFade, 56, custom);
                        drawTiltedRing(buf, mat, b.pos, rHoriz * 0.94, b.radius * 0.055, -time * 0.4, 0.12, 0.08, 0xFFFFFF, 0.92f * uFade, 56, custom);
                        drawTiltedRing(buf, mat, b.pos, rHoriz * 0.82, b.radius * 0.08, -time * 0.7, -0.68, 0.42, 0xFF42C8, 0.78f * uFade, 48, custom);

                        // 32 道立体放射白紫空间光柱
                        if (u < 0.78f) {
                            float beamFade = (float) Math.pow(1f - u / 0.78f, 1.2);
                            drawRadialBeams(buf, mat, b.pos, cam, b.radius * 0.12, b.radius * (0.35 + 1.15 * expand), b.radius * 0.045, 32, time * 0.4f, 0xFAF0FF, 0.92f * beamFade, custom);
                        }

                        // 12 条苍/赫/紫三色撕裂巨型三维闪电弧
                        if (u < 0.85f) {
                            float arcFade = (1f - u / 0.85f);
                            double arcR = b.radius * (0.25 + 0.82 * expand);
                            int seedBase = (int) (tick / 2) * 17;
                            for (int i = 0; i < 12; i++) {
                                double th = i * Math.PI * 2.0 / 12.0 + time * 0.3;
                                double ph = ((i % 3) - 1) * 0.65;
                                Vec3 end = b.pos.add(
                                    Math.cos(th) * Math.cos(ph) * arcR,
                                    Math.sin(ph) * arcR,
                                    Math.sin(th) * Math.cos(ph) * arcR
                                );
                                int col = switch (i % 3) {
                                    case 0 -> 0x35C2FF; // 苍残余电弧
                                    case 1 -> 0xFF3545; // 赫残余电弧
                                    default -> 0xE2A0FF; // 虚式紫电弧
                                };
                                drawLightningSegment(buf, mat, b.pos, end, cam, Math.max(0.22, b.radius * 0.015), arcR * 0.16, col, 0.90f * arcFade, seedBase + i * 43, custom);
                            }
                        }
                    }
                }
            }
        }

        // 5) 赫·爆裂 —— 以玩家为顶点的 45 格 70° 圆锥形斥力爆炸
        for (TrackedConeBlast c : CONES) {
            float age = tick - c.bornTick + pt;
            float t = age / Math.max(1f, c.life);
            if (t < 0f || t >= 1f) continue;
            renderRedBurstCone(buf, mat, c, cam, t, time, custom);
        }

        BufferUploader.drawWithShader(buf.end());
    }

    /** 苍 / 茈 周围环绕的细小纯白丝线（优雅多倾角 3D 立体细丝，非人工大圆环）。 */
    private static void drawFineWhiteFilaments(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 cam, double size, float time, int count, int whiteRgb, int accentRgb, float alpha, boolean custom) {
        int segs = 22;
        for (int i = 0; i < count; i++) {
            double seed = i * 1.6180339887;
            double orbitR = size * (1.02 + 0.56 * ((i * 37 % 11) / 10.0));
            double halfW = Math.max(0.014, size * (0.015 + (i % 3) * 0.005));
            double tiltX = (hash(i * 19 + 3) - 0.5) * Math.PI * 1.35;
            double tiltZ = (hash(i * 31 + 7) - 0.5) * Math.PI * 1.35;
            double dirSign = (i % 2 == 0) ? 1.0 : -1.0;
            double speed = (1.6 + (i % 4) * 0.55) * dirSign;
            double head = time * speed + seed * 4.2;
            double arcLen = Math.PI * (0.62 + 0.48 * ((i * 13 % 7) / 6.0));

            double cx = Math.cos(tiltX), sx = Math.sin(tiltX);
            double cz = Math.cos(tiltZ), sz = Math.sin(tiltZ);
            Vec3 u = new Vec3(cz, sz, 0).normalize();
            Vec3 v = new Vec3(-sz * cx, cz * cx, sx).normalize();
            Vec3 w = u.cross(v).normalize();

            int col = (i % 4 == 0) ? accentRgb : whiteRgb;
            Vec3 prev = null;
            for (int s = 0; s <= segs; s++) {
                float f = (float) s / segs;
                double ang = head - f * arcLen;
                double wave = Math.sin(ang * 3.0 + time * 4.5 + i) * size * 0.08;
                Vec3 cur = center
                    .add(u.scale(Math.cos(ang) * orbitR))
                    .add(v.scale(Math.sin(ang) * orbitR))
                    .add(w.scale(wave));
                if (prev != null) {
                    float env = Mth.sin(f * (float) Math.PI);
                    drawCameraRibbonSegment(buf, mat, prev, cur, cam, halfW * (0.35 + 0.65 * env), (float) (s - 1) / segs, f, col, alpha * env, custom);
                }
                prev = cur;
            }
        }
    }

    /** 苍 / 茈 表面向上及四周舔舐跳动的等离子火舌丝。 */
    private static void drawFlameWisps(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 cam, double size, float time, int count, int outerRgb, int coreRgb, float alpha, boolean custom) {
        int segs = 7;
        for (int i = 0; i < count; i++) {
            float cycle = (time * 1.85f + i / (float) count) % 1.0f;
            double th = i * 2.39996 + Math.floor(time * 1.85f + i / (float) count) * 1.3;
            double elev = (hash(i * 23 + (int) (time * 2)) - 0.3) * 1.1;
            Vec3 dir = new Vec3(Math.cos(th) * Math.cos(elev), Math.sin(elev) + 0.35, Math.sin(th) * Math.cos(elev)).normalize();
            Vec3 side = perp(dir);
            Vec3 prev = center.add(dir.scale(size * 0.45));
            float envLife = Mth.sin(cycle * (float) Math.PI);
            for (int s = 1; s <= segs; s++) {
                float f = (float) s / segs;
                double reach = size * (0.45 + (0.65 + 0.55 * cycle) * f);
                double curl = Math.sin(f * 5.2 - time * 8.0 + i * 2.1) * size * 0.22 * f;
                Vec3 cur = center.add(dir.scale(reach)).add(0, size * 0.28 * f * f, 0).add(side.scale(curl));
                double hw = size * 0.10 * (1.0 - f * 0.72);
                int col = f < 0.45f ? coreRgb : outerRgb;
                drawCameraRibbonSegment(buf, mat, prev, cur, cam, hw, (float) (s - 1) / segs, f, col, alpha * envLife * (1.0f - f * 0.5f), custom);
                prev = cur;
            }
        }
    }

    /** 赫：极小红矮星周围标志性的交叉绯红炫光翼（留空球心区域，绝不遮挡红矮星旋转白斑）。 */
    private static void drawRedCrossFlare(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 cam, double dwarfR, float time, float alpha, boolean custom) {
        Vec3 view = cam.subtract(center);
        if (view.lengthSqr() < 1e-5) return;
        view = view.normalize();
        Vec3 right = perp(view);
        Vec3 up = view.cross(right).normalize();
        double spin = time * 0.45;
        for (int k = 0; k < 2; k++) {
            double ang = spin + k * Math.PI * 0.5 + 0.55;
            Vec3 axis = right.scale(Math.cos(ang)).add(up.scale(Math.sin(ang)));
            // 从球体外缘向两侧展开，避免挡住红矮星本体
            for (int side = -1; side <= 1; side += 2) {
                Vec3 a = center.add(axis.scale(side * dwarfR * 1.18));
                Vec3 b = center.add(axis.scale(side * dwarfR * 4.4));
                drawCameraRibbonSegment(buf, mat, a, b, cam, dwarfR * 0.28, 0f, 1f, 0xE60C08, alpha * 0.68f, custom);
                drawCameraRibbonSegment(buf, mat, a, center.add(axis.scale(side * dwarfR * 2.8)), cam, dwarfR * 0.08, 0f, 1f, 0xFFD0C8, alpha * 0.55f, custom);
            }
        }
    }

    /** 赫：紧紧缠绕红矮星外缘并沿拖尾跳跃的纯正猩红电流。 */
    private static void drawRedLightningWrap(BufferBuilder buf, Matrix4f mat, Vec3 center, ArrayDeque<Vec3> trail, Vec3 cam, double dwarfR, float time, int count, boolean custom) {
        int seedBase = (int) (tick) * 37;
        for (int i = 0; i < count; i++) {
            double a1 = i * 2.39996 + time * 3.8;
            double a2 = a1 + 1.45 + hash(seedBase + i * 7) * 0.8;
            double r1 = dwarfR * (1.28 + 0.90 * hash(seedBase + i * 11));
            double r2 = dwarfR * (1.35 + 1.10 * hash(seedBase + i * 17));
            double y1 = (hash(seedBase + i * 23) - 0.5) * 1.3 * r1;
            double y2 = (hash(seedBase + i * 29) - 0.5) * 1.3 * r2;
            Vec3 p0 = center.add(Math.cos(a1) * r1, y1, Math.sin(a1) * r1);
            Vec3 p1 = center.add(Math.cos(a2) * r2, y2, Math.sin(a2) * r2);
            // 高饱和猩红外弧 + 极细炽红亮芯
            drawLightningSegment(buf, mat, p0, p1, cam, Math.max(0.015, dwarfR * 0.11), dwarfR * 0.48, 0xEB0C08, 0.95f, seedBase + i * 13, custom);
            drawLightningSegment(buf, mat, p0, p1, cam, Math.max(0.006, dwarfR * 0.038), dwarfR * 0.48, 0xFFD8D0, 0.88f, seedBase + i * 13, custom);
        }
        // 沿红色拖尾也缠绕跳动红电流
        if (trail != null && trail.size() >= 3) {
            Vec3[] pts = trail.toArray(new Vec3[0]);
            int last = pts.length - 1;
            int mid = Math.max(0, last - Math.min(7, last));
            drawLightningSegment(buf, mat, pts[last], pts[mid], cam, Math.max(0.018, dwarfR * 0.13), dwarfR * 0.65, 0xF0100A, 0.92f, seedBase + 101, custom);
            drawLightningSegment(buf, mat, pts[last], pts[mid], cam, Math.max(0.007, dwarfR * 0.045), dwarfR * 0.65, 0xFFD4CC, 0.85f, seedBase + 101, custom);
        }
    }

    /** 茈：从球心向外撕裂迸射的狂暴紫白分叉闪电（贴合茈动画参考图）。 */
    private static void drawOutwardLightningBolts(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 cam, double reach, float time, int count, int outerRgb, int coreRgb, float alpha, boolean custom) {
        int seedBase = (int) (tick) * 29;
        for (int i = 0; i < count; i++) {
            double th = i * 2.39996 + time * 1.1 + (hash(seedBase + i * 5) - 0.5) * 0.45;
            double ph = (hash(seedBase + i * 11) - 0.5) * 2.1;
            Vec3 dir = new Vec3(Math.cos(th) * Math.cos(ph), Math.sin(ph), Math.sin(th) * Math.cos(ph)).normalize();
            double len = reach * (0.72 + 0.55 * hash(seedBase + i * 19));
            Vec3 p0 = center.add(dir.scale(reach * 0.18));
            Vec3 p1 = center.add(dir.scale(len));
            drawLightningSegment(buf, mat, p0, p1, cam, Math.max(0.035, reach * 0.032), reach * 0.16, outerRgb, alpha * 0.90f, seedBase + i * 17, custom);
            drawLightningSegment(buf, mat, p0, p1, cam, Math.max(0.016, reach * 0.014), reach * 0.16, coreRgb, alpha, seedBase + i * 17, custom);
        }
    }

    /** 赫·爆裂：以玩家为发散点、前方 45 格 70° 圆锥形斥力爆炸（立体锥壳 + 8 道超音速冲击环 + 18 道发散光束 + 10 条狂暴红电弧）。 */
    private static void renderRedBurstCone(BufferBuilder buf, Matrix4f mat, TrackedConeBlast c, Vec3 cam, float t, float time, boolean custom) {
        Vec3 dir = c.dir;
        Vec3 u = perp(dir), v = dir.cross(u).normalize();
        double tanHalf = Math.tan(c.halfAngleRad);
        float expand = (float) Math.pow(Mth.clamp(t * 2.4f, 0f, 1f), 0.48);
        float fade = (float) Math.pow(1f - t, 1.35);
        double curLen = c.range * Math.min(1.0, 0.18 + 0.82 * expand);
        double tipR = 0.24;
        double endR = Math.max(1.0, curLen * tanHalf);

        // 1) 双层 3D 圆锥冲击外壳（高饱和深红斥力波外壁 + 炽红内壁，避免中心死白）
        drawConeShell(buf, mat, c.origin, dir, u, v, curLen, tipR, endR * 0.72, 0xFF3822, 0.28f * fade, 24, custom);
        drawConeShell(buf, mat, c.origin, dir, u, v, curLen, tipR * 1.35, endR, 0xCC0A10, 0.36f * fade, 28, custom);

        // 2) 8 道沿圆锥高速向前扩散的圆形斥力音爆环（半径严格随 d * tan(35°) 放大）
        for (int i = 0; i < 8; i++) {
            float prog = (t * 1.35f + i / 8.0f) % 1.0f;
            double d = 1.6 + prog * (curLen - 1.6);
            if (d > curLen) continue;
            double ringR = Math.max(0.55, d * tanHalf * (0.82 + 0.22 * prog));
            float ringFade = fade * Mth.sin(prog * (float) Math.PI);
            if (ringFade < 0.03f) continue;
            Vec3 center = c.origin.add(dir.scale(d));
            drawOrientedRing(buf, mat, center, u, v, ringR, 0.24 + d * 0.025, 0xE60C08, 0.88f * ringFade, 36, custom);
            drawOrientedRing(buf, mat, center, u, v, ringR * 0.94, 0.07 + d * 0.008, 0xFFD4CC, 0.76f * ringFade, 32, custom);
        }

        // 3) 18 道从顶点发散沿锥壁喷射的高饱和猩红斥力射线
        for (int i = 0; i < 18; i++) {
            double ang = i * Math.PI * 2.0 / 18.0 + time * 0.45;
            double rScale = (i % 2 == 0) ? 0.96 : 0.62;
            Vec3 radial = u.scale(Math.cos(ang)).add(v.scale(Math.sin(ang)));
            Vec3 end = c.origin.add(dir.scale(curLen)).add(radial.scale(endR * rScale));
            int col = (i % 4 == 0) ? 0xFFD2C8 : 0xEB100A;
            drawCameraRibbonSegment(buf, mat, c.origin.add(dir.scale(0.8)), end, cam, 0.15 + 0.10 * fade, 0f, 1f, col, 0.80f * fade, custom);
        }

        // 4) 10 条沿 45 格圆锥撕裂奔涌的狂暴猩红闪电
        int seedBase = (int) (tick) * 41;
        for (int i = 0; i < 10; i++) {
            double ang = i * Math.PI * 2.0 / 10.0 + time * 1.2;
            Vec3 radial = u.scale(Math.cos(ang)).add(v.scale(Math.sin(ang)));
            double reach = curLen * (0.68 + 0.32 * hash(seedBase + i * 13));
            Vec3 end = c.origin.add(dir.scale(reach)).add(radial.scale(reach * tanHalf * (0.45 + 0.45 * hash(seedBase + i * 7))));
            drawLightningSegment(buf, mat, c.origin.add(dir.scale(0.6)), end, cam, 0.19, 1.45, 0xE60C08, 0.92f * fade, seedBase + i * 23, custom);
            drawLightningSegment(buf, mat, c.origin.add(dir.scale(0.6)), end, cam, 0.065, 1.45, 0xFFD8D0, 0.84f * fade, seedBase + i * 23, custom);
        }
    }

    private static void drawConeShell(BufferBuilder buf, Matrix4f mat, Vec3 origin, Vec3 dir, Vec3 u, Vec3 v, double length, double r0, double r1, int rgb, float alpha, int segs, boolean custom) {
        if (alpha <= 0.01f || length <= 0.1) return;
        Vec3 tip = origin.add(dir.scale(0.35));
        Vec3 far = origin.add(dir.scale(length));
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0 / segs;
            double a1 = (i + 1) * Math.PI * 2.0 / segs;
            Vec3 d0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0)));
            Vec3 d1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
            beamQuad(buf, mat,
                tip.add(d0.scale(r0)), tip.add(d1.scale(r0)),
                far.add(d1.scale(r1)), far.add(d0.scale(r1)),
                0f, 1f, rgb, alpha, custom);
        }
    }

    // ------------------------------------------------------------ 几何原语辅助

    private static void drawOrientedRing(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 u, Vec3 v, double radius, double halfWidth, int rgb, float alpha, int segs, boolean custom) {
        if (alpha <= 0.01f || radius <= 0.01) return;
        double r0 = Math.max(0.01, radius - halfWidth);
        double r1 = radius + halfWidth;
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0 / segs;
            double a1 = (i + 1) * Math.PI * 2.0 / segs;
            Vec3 d0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0)));
            Vec3 d1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
            float u0 = (float) i / segs;
            float u1 = (float) (i + 1) / segs;
            beamQuad(buf, mat,
                center.add(d0.scale(r0)), center.add(d0.scale(r1)),
                center.add(d1.scale(r1)), center.add(d1.scale(r0)),
                u0, u1, rgb, alpha, custom);
        }
    }

    private static void drawTiltedRing(BufferBuilder buf, Matrix4f mat, Vec3 center, double radius, double halfWidth, double spin, double tiltX, double tiltZ, int rgb, float alpha, int segs, boolean custom) {
        // 构造带倾角与自旋的正交平面基向量
        double cx = Math.cos(tiltX), sx = Math.sin(tiltX);
        double cz = Math.cos(tiltZ), sz = Math.sin(tiltZ);
        Vec3 u0 = new Vec3(cz, sz, 0);
        Vec3 v0 = new Vec3(-sz * cx, cz * cx, sx);
        double cs = Math.cos(spin), ss = Math.sin(spin);
        Vec3 u = u0.scale(cs).add(v0.scale(ss)).normalize();
        Vec3 v = v0.scale(cs).subtract(u0.scale(ss)).normalize();
        drawOrientedRing(buf, mat, center, u, v, radius, halfWidth, rgb, alpha, segs, custom);
    }

    private static void drawCylinder(BufferBuilder buf, Matrix4f mat, Vec3 from, Vec3 dir, Vec3 u, Vec3 v, double length, double radius, int rgb, float alpha, int segs, boolean custom) {
        Vec3 to = from.add(dir.scale(length));
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0 / segs;
            double a1 = (i + 1) * Math.PI * 2.0 / segs;
            Vec3 o0 = u.scale(Math.cos(a0) * radius).add(v.scale(Math.sin(a0) * radius));
            Vec3 o1 = u.scale(Math.cos(a1) * radius).add(v.scale(Math.sin(a1) * radius));
            beamQuad(buf, mat, from.add(o0), from.add(o1), to.add(o1), to.add(o0), 0f, 1f, rgb, alpha, custom);
        }
    }

    private static void drawBeamHelix(BufferBuilder buf, Matrix4f mat, Vec3 from, Vec3 dir, Vec3 u, Vec3 v, Vec3 cam, double length, double radius, double halfW, double phase, int rgb, float alpha, boolean custom) {
        int steps = Math.min(40, Math.max(10, (int) (length * 0.9)));
        Vec3 prev = null;
        for (int i = 0; i <= steps; i++) {
            float f = (float) i / steps;
            double dist = length * f;
            double ang = phase + dist * 0.55;
            Vec3 cur = from.add(dir.scale(dist)).add(u.scale(Math.cos(ang) * radius)).add(v.scale(Math.sin(ang) * radius));
            if (prev != null) {
                drawCameraRibbonSegment(buf, mat, prev, cur, cam, halfW, (float) (i - 1) / steps, f, rgb, alpha * (1f - f * 0.35f), custom);
            }
            prev = cur;
        }
    }

    private static void drawOrbitalHelix(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 cam, double radius, double halfW, double phase, double tilt, int rgb, float alpha, boolean custom) {
        int segs = 28;
        Vec3 prev = null;
        for (int i = 0; i <= segs; i++) {
            float f = (float) i / segs;
            double a = phase + f * Math.PI * 1.65;
            double x = Math.cos(a) * radius;
            double z = Math.sin(a) * radius;
            double y = Math.sin(a * 2.0 + tilt) * radius * 0.42;
            Vec3 cur = center.add(x, y, z);
            if (prev != null) {
                float env = Mth.sin(f * (float) Math.PI);
                drawCameraRibbonSegment(buf, mat, prev, cur, cam, halfW * (0.4 + 0.6 * env), (float) (i - 1) / segs, f, rgb, alpha * env, custom);
            }
            prev = cur;
        }
    }

    private static void drawSpinWake(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 side, Vec3 cam, double headAng, double radius, double arcLen, int rgb, float alpha, boolean custom) {
        int segs = 16;
        Vec3 prev = null;
        for (int i = 0; i <= segs; i++) {
            float f = (float) i / segs;
            double a = headAng - f * arcLen * 2.4;
            double r = radius * (1.0 + f * 0.35);
            Vec3 cur = center.add(side.scale(Math.cos(a) * r)).add(0, Math.sin(a) * r, 0);
            if (prev != null) {
                drawCameraRibbonSegment(buf, mat, prev, cur, cam, 0.24 * (1f - f * 0.7f), (float) (i - 1) / segs, f, rgb, alpha * (1f - f), custom);
            }
            prev = cur;
        }
    }

    private static void drawTrailRibbon(BufferBuilder buf, Matrix4f mat, ArrayDeque<Vec3> trail, Vec3 cam, double baseW, int rgb, float alpha, boolean custom) {
        int n = trail.size();
        if (n < 2) return;
        Vec3[] pts = trail.toArray(new Vec3[0]);
        for (int i = 0; i < n - 1; i++) {
            float f0 = (float) i / (n - 1);
            float f1 = (float) (i + 1) / (n - 1);
            double w = baseW * (0.22 + 0.78 * f1);
            float a = alpha * f1 * f1;
            if (a > 0.02f) {
                drawCameraRibbonSegment(buf, mat, pts[i], pts[i + 1], cam, w, f0, f1, rgb, a, custom);
            }
        }
    }

    private static void drawInwardCracks(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 cam, double radius, float time, int count, int rgb, float alpha, boolean custom) {
        for (int i = 0; i < count; i++) {
            float phase = (time * 0.9f + i / (float) count) % 1.0f;
            double ang = i * 2.39996 + time * 0.4;
            double elev = Math.sin(i * 1.7 + time * 0.3) * 0.75;
            Vec3 dir = new Vec3(Math.cos(ang) * Math.cos(elev), Math.sin(elev), Math.sin(ang) * Math.cos(elev)).normalize();
            double outer = radius * (2.6 - phase * 1.65);
            double inner = Math.max(radius * 0.35, outer - radius * 0.85);
            float env = Mth.sin(phase * (float) Math.PI);
            drawCameraRibbonSegment(buf, mat, center.add(dir.scale(outer)), center.add(dir.scale(inner)), cam, radius * 0.055, 0f, 1f, rgb, alpha * env, custom);
        }
    }

    private static void drawArcWeb(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 cam, double radius, float time, int count, int rgb, float alpha, boolean custom) {
        int seedBase = (int) (tick / 2) * 29;
        for (int i = 0; i < count; i++) {
            double a1 = i * 2.39996 + time * 0.9;
            double a2 = a1 + 1.25;
            Vec3 p0 = center.add(Math.cos(a1) * radius, Math.sin(a1 * 1.7) * radius * 0.55, Math.sin(a1) * radius);
            Vec3 p1 = center.add(Math.cos(a2) * radius, Math.cos(a2 * 1.3) * radius * 0.55, Math.sin(a2) * radius);
            drawLightningSegment(buf, mat, p0, p1, cam, radius * 0.045, radius * 0.25, rgb, alpha, seedBase + i * 13, custom);
        }
    }

    private static void drawRadialBeams(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 cam, double r0, double r1, double halfW, int count, float spin, int rgb, float alpha, boolean custom) {
        if (alpha <= 0.01f) return;
        for (int i = 0; i < count; i++) {
            // Fibonacci 球面均匀立体分布
            double y = 1.0 - (i + 0.5) * 2.0 / count;
            double rad = Math.sqrt(Math.max(0.0, 1.0 - y * y));
            double th = i * 2.3999632 + spin;
            Vec3 dir = new Vec3(Math.cos(th) * rad, y, Math.sin(th) * rad);
            drawCameraRibbonSegment(buf, mat, center.add(dir.scale(r0)), center.add(dir.scale(r1)), cam, halfW, 0f, 1f, rgb, alpha, custom);
        }
    }

    private static void drawLightningSegment(BufferBuilder buf, Matrix4f mat, Vec3 start, Vec3 end, Vec3 cam, double halfW, double jitter, int rgb, float alpha, int seed, boolean custom) {
        int segs = 5;
        Vec3 prev = start;
        Vec3 delta = end.subtract(start);
        if (delta.lengthSqr() < 1e-5) return;
        Vec3 u = perp(delta.normalize());
        Vec3 v = delta.normalize().cross(u).normalize();
        for (int i = 1; i <= segs; i++) {
            float f = (float) i / segs;
            Vec3 cur = start.add(delta.scale(f));
            if (i < segs) {
                double j1 = (hash(seed + i * 17) - 0.5) * 2.0 * jitter;
                double j2 = (hash(seed + i * 31 + 7) - 0.5) * 2.0 * jitter;
                cur = cur.add(u.scale(j1)).add(v.scale(j2));
            }
            drawCameraRibbonSegment(buf, mat, prev, cur, cam, halfW, (float) (i - 1) / segs, f, rgb, alpha, custom);
            prev = cur;
        }
    }

    private static void drawCameraRibbonSegment(BufferBuilder buf, Matrix4f mat, Vec3 a, Vec3 b, Vec3 cam, double halfW, float u0, float u1, int rgb, float alpha, boolean custom) {
        Vec3 seg = b.subtract(a);
        if (seg.lengthSqr() < 1e-7) return;
        Vec3 view = cam.subtract(a.add(b).scale(0.5));
        if (view.lengthSqr() < 1e-7) return;
        Vec3 side = seg.cross(view);
        if (side.lengthSqr() < 1e-7) return;
        side = side.normalize().scale(halfW);
        beamQuad(buf, mat, a.subtract(side), a.add(side), b.add(side), b.subtract(side), u0, u1, rgb, alpha, custom);
    }

    private static void beamQuad(BufferBuilder buf, Matrix4f mat, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float u0, float u1, int rgb, float alpha, boolean custom) {
        float r = ((rgb >> 16) & 255) / 255f;
        float g = ((rgb >> 8) & 255) / 255f;
        float b = (rgb & 255) / 255f;
        float a = Mth.clamp(alpha, 0f, 1f);
        if (custom) {
            buf.vertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).color(r, g, b, a).uv(u0, 0f).endVertex();
            buf.vertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).color(r, g, b, a).uv(u0, 1f).endVertex();
            buf.vertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).color(r, g, b, a).uv(u1, 1f).endVertex();
            buf.vertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).color(r, g, b, a).uv(u1, 0f).endVertex();
        } else {
            buf.vertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).color(r, g, b, a).endVertex();
            buf.vertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).color(r, g, b, a).endVertex();
            buf.vertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).color(r, g, b, a).endVertex();
            buf.vertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).color(r, g, b, a).endVertex();
        }
    }

    private static Vec3 perp(Vec3 d) {
        Vec3 a = Math.abs(d.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 p = d.cross(a);
        return p.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : p.normalize();
    }

    private static Vec3 cameraSideOf(Vec3 at) {
        var mc = Minecraft.getInstance();
        Vec3 eye = mc.player == null ? at.add(1, 0, 0) : mc.player.getEyePosition();
        Vec3 dir = at.subtract(eye).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) return new Vec3(1, 0, 0);
        dir = dir.normalize();
        return new Vec3(-dir.z, 0, dir.x);
    }

    private static Vec3 randomUnit(net.minecraft.util.RandomSource rnd) {
        double u = rnd.nextDouble() * 2.0 - 1.0;
        double th = rnd.nextDouble() * Math.PI * 2.0;
        double r = Math.sqrt(Math.max(0.0, 1.0 - u * u));
        return new Vec3(r * Math.cos(th), u, r * Math.sin(th));
    }

    private static double hash(int x) {
        x = ((x >>> 16) ^ x) * 0x45d9f3b;
        x = ((x >>> 16) ^ x) * 0x45d9f3b;
        x = (x >>> 16) ^ x;
        return (x & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
    }
}
