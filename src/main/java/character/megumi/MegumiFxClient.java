package character.megumi;

import cn.blockforge.generated.nnnnr1201forge2.ShadowSystem;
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
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.*;

/**
 * 十种影法术（伏黑惠）全套 3D GLSL 着色器特效、镜头震动、动态粒子与立体音效渲染器（客户端专用）。
 *
 * <p>由 {@code CharacterClient.install()} 显式接线，不加 {@code @Mod.EventBusSubscriber}，
 * 专用服务端绝不会加载本类。</p>
 */
public final class MegumiFxClient {
    private static final int MAX_EFFECTS = 160;

    private static final DustParticleOptions DUST_INK = new DustParticleOptions(new Vector3f(0.05f, 0.06f, 0.11f), 1.35f);
    private static final DustParticleOptions DUST_INDIGO = new DustParticleOptions(new Vector3f(0.24f, 0.42f, 0.85f), 0.95f);
    private static final DustParticleOptions DUST_LIGHTNING = new DustParticleOptions(new Vector3f(0.72f, 0.86f, 1.0f), 1.05f);
    private static final DustParticleOptions DUST_WATER = new DustParticleOptions(new Vector3f(0.22f, 0.72f, 1.0f), 1.15f);
    private static final DustParticleOptions DUST_CRIMSON = new DustParticleOptions(new Vector3f(0.95f, 0.14f, 0.22f), 1.10f);
    private static final DustParticleOptions DUST_GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.84f, 0.32f), 1.05f);
    private static final DustParticleOptions DUST_EMERALD = new DustParticleOptions(new Vector3f(0.32f, 1.0f, 0.68f), 0.95f);

    private static final class ActiveFx {
        final ShadowSystem.Fx fx;
        final long startTick;
        long lastParticleTick;

        ActiveFx(ShadowSystem.Fx fx, long startTick) {
            this.fx = fx;
            this.startTick = startTick;
            this.lastParticleTick = startTick - 1;
        }
    }

    private static boolean installed;
    private static ShaderInstance inkShader;
    private static ShaderInstance energyShader;
    private static boolean shaderWarned;

    private static long tick;
    private static float shakeStrength;
    private static final List<ActiveFx> EFFECTS = new ArrayList<>();

    private MegumiFxClient() {}

    // ------------------------------------------------------------ 接线与着色器

    public static void install() {
        if (installed) return;
        installed = true;
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(MegumiFxClient::registerShaders);

        var gameBus = MinecraftForge.EVENT_BUS;
        gameBus.addListener(MegumiFxClient::onClientTick);
        gameBus.addListener(MegumiFxClient::onRenderLevel);
        gameBus.addListener(MegumiFxClient::onCameraShake);
        gameBus.addListener(MegumiFxClient::onLogout);
    }

    private static void registerShaders(RegisterShadersEvent e) {
        inkShader = null;
        energyShader = null;
        shaderWarned = false;
        try {
            e.registerShader(
                new ShaderInstance(
                    e.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "ten_shadows_ink"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                s -> inkShader = s
            );
            e.registerShader(
                new ShaderInstance(
                    e.getResourceProvider(),
                    new ResourceLocation("jujutsu_kaisen_cursed_paths", "ten_shadows_energy"),
                    DefaultVertexFormat.POSITION_COLOR_TEX
                ),
                s -> energyShader = s
            );
        } catch (IOException | RuntimeException ex) {
            shaderWarned = true;
            LogUtils.getLogger().warn("[十种影法术] GLSL 着色器加载失败，自动回退基础渲染", ex);
        }
    }

    public static void clear() {
        EFFECTS.clear();
        shakeStrength = 0f;
        tick = 0;
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
    }

    // ------------------------------------------------------------ 接收特效包 + 音效 + 震屏

    public static void receive(ShadowSystem.Fx fx) {
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || fx == null) return;

        // 嵌合暗翳庭：心跳包刷新同一个领域中心，避免叠加重复渲染
        if (fx.kind() == MegumiFx.DOMAIN_GARDEN) {
            EFFECTS.removeIf(a -> a.fx.kind() == MegumiFx.DOMAIN_GARDEN && a.fx.from().distanceToSqr(fx.from()) < 16.0);
        }

        if (EFFECTS.size() >= MAX_EFFECTS) EFFECTS.remove(0);
        EFFECTS.add(new ActiveFx(fx, tick));

        triggerImpactAudioAndShake(mc, level, fx);
        emitBurstParticles(level, fx);
    }

    private static void triggerImpactAudioAndShake(Minecraft mc, ClientLevel level, ShadowSystem.Fx fx) {
        Vec3 at = fx.from();
        double dist = mc.player == null ? 999.0 : mc.player.position().distanceTo(at);
        float prox = (float) Mth.clamp(1.0 - dist / 42.0, 0.0, 1.0);

        switch (fx.kind()) {
            case MegumiFx.INK_POOL -> {
                playLocal(level, at, SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.35f, 0.55f);
                playLocal(level, at, SoundEvents.BUCKET_EMPTY_LAVA, 0.70f, 0.65f);
                if (fx.radius() >= 2.0f) addShake(0.32f * prox);
            }
            case MegumiFx.NUE_LIGHTNING -> {
                playLocal(level, fx.to(), SoundEvents.LIGHTNING_BOLT_THUNDER, 1.65f, 1.15f);
                playLocal(level, fx.to(), SoundEvents.LIGHTNING_BOLT_IMPACT, 1.45f, 1.05f);
                addShake(0.55f * prox);
            }
            case MegumiFx.ELEPHANT_WATER -> {
                playLocal(level, at, SoundEvents.TRIDENT_RIPTIDE_3, 1.35f, 0.72f);
                playLocal(level, fx.to(), SoundEvents.GENERIC_SPLASH, 1.45f, 0.65f);
                addShake(0.38f * prox);
            }
            case MegumiFx.TOAD_TONGUE -> {
                playLocal(level, fx.to(), SoundEvents.SLIME_ATTACK, 1.15f, 0.68f);
                playLocal(level, fx.to(), SoundEvents.FISHING_BOBBER_RETRIEVE, 1.0f, 0.75f);
            }
            case MegumiFx.DEER_SANCTUARY -> {
                playLocal(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 0.85f, 1.35f);
                playLocal(level, at, SoundEvents.BEACON_POWER_SELECT, 0.50f, 1.40f);
            }
            case MegumiFx.SHADOW_STEP -> {
                playLocal(level, fx.to(), SoundEvents.ENDERMAN_TELEPORT, 1.25f, 0.55f);
                playLocal(level, fx.to(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.35f, 0.65f);
                playLocal(level, fx.to(), SoundEvents.SCULK_BLOCK_BREAK, 1.20f, 0.50f);
                addShake(0.55f * prox);
            }
            case MegumiFx.DOG_CLAW -> {
                playLocal(level, fx.to(), SoundEvents.WOLF_GROWL, 1.35f, 0.65f);
                playLocal(level, fx.to(), SoundEvents.PLAYER_ATTACK_CRIT, 1.50f, 0.72f);
                playLocal(level, fx.to(), SoundEvents.TRIDENT_HIT, 1.20f, 0.80f);
                addShake(0.50f * prox);
            }
            case MegumiFx.SERPENT_ERUPT -> {
                playLocal(level, at, SoundEvents.GENERIC_EXPLODE, 1.45f, 0.58f);
                playLocal(level, at, SoundEvents.ENDER_DRAGON_GROWL, 1.15f, 0.72f);
                playLocal(level, at, SoundEvents.DEEPSLATE_BREAK, 1.40f, 0.50f);
                addShake(0.75f * prox);
            }
            case MegumiFx.ELEPHANT_CRASH -> {
                playLocal(level, at, SoundEvents.GENERIC_EXPLODE, 2.20f, 0.45f);
                playLocal(level, at, SoundEvents.WARDEN_SONIC_BOOM, 1.55f, 0.55f);
                playLocal(level, at, SoundEvents.RAVAGER_ROAR, 1.35f, 0.65f);
                playLocal(level, at, SoundEvents.TRIDENT_RIPTIDE_3, 1.60f, 0.60f);
                addShake(1.15f * prox);
            }
            case MegumiFx.OX_CHARGE -> {
                playLocal(level, at, SoundEvents.RAVAGER_ATTACK, 1.45f, 0.65f);
                playLocal(level, at, SoundEvents.GENERIC_EXPLODE, 1.15f, 0.82f);
                addShake(0.55f * prox);
            }
            case MegumiFx.TIGER_REND -> {
                playLocal(level, at, SoundEvents.RAVAGER_ROAR, 1.20f, 0.95f);
                playLocal(level, at, SoundEvents.PLAYER_ATTACK_SWEEP, 1.55f, 0.58f);
                addShake(0.50f * prox);
            }
            case MegumiFx.RABBIT_MIST -> {
                playLocal(level, at, SoundEvents.RABBIT_JUMP, 0.90f, 0.75f);
                playLocal(level, at, SoundEvents.FIRE_EXTINGUISH, 0.55f, 0.65f);
            }
            case MegumiFx.DOMAIN_GARDEN -> {
                // 首次展开（ticks >= 50）才触发强震与深渊巨响，心跳续期轻柔
                if (fx.ticks() >= 50) {
                    playLocal(level, at, SoundEvents.WARDEN_EMERGE, 2.0f, 0.55f);
                    playLocal(level, at, SoundEvents.END_PORTAL_SPAWN, 1.6f, 0.52f);
                    addShake(1.10f * prox);
                }
            }
            case MegumiFx.MAHORAGA_DESCENT -> {
                playLocal(level, at, SoundEvents.BELL_RESONATE, 2.6f, 0.55f);
                playLocal(level, at, SoundEvents.LIGHTNING_BOLT_THUNDER, 2.4f, 0.58f);
                playLocal(level, at, SoundEvents.WARDEN_SONIC_BOOM, 2.2f, 0.48f);
                playLocal(level, at, SoundEvents.END_PORTAL_SPAWN, 1.8f, 0.65f);
                addShake(1.40f * prox);
            }
            default -> {}
        }
    }

    private static void addShake(float amount) {
        shakeStrength = Math.min(2.2f, Math.max(shakeStrength, amount));
    }

    private static void playLocal(ClientLevel level, Vec3 at, SoundEvent sound, float vol, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, vol, pitch, false);
    }

    private static void onCameraShake(ViewportEvent.ComputeCameraAngles e) {
        if (shakeStrength <= 0.01f) return;
        float t = (tick + (float) e.getPartialTick()) * 1.9f;
        float amp = shakeStrength * 2.4f;
        e.setYaw(e.getYaw() + Mth.sin(t * 2.3f) * amp);
        e.setPitch(e.getPitch() + Mth.cos(t * 2.9f) * amp * 0.75f);
        e.setRoll(e.getRoll() + Mth.sin(t * 3.7f) * amp * 0.65f);
    }

    private static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) return;
        tick++;
        shakeStrength *= 0.84f;
        if (shakeStrength < 0.01f) shakeStrength = 0f;

        Iterator<ActiveFx> it = EFFECTS.iterator();
        while (it.hasNext()) {
            ActiveFx a = it.next();
            if (tick - a.startTick >= Math.max(1, a.fx.ticks())) {
                it.remove();
                continue;
            }
            if (a.lastParticleTick < tick) {
                a.lastParticleTick = tick;
                emitTickParticles(level, a);
            }
        }
    }

    // ------------------------------------------------------------ 动态粒子发射

    private static void emitBurstParticles(ClientLevel level, ShadowSystem.Fx fx) {
        var rnd = level.random;
        Vec3 from = fx.from();
        Vec3 to = fx.to();
        float r = Math.max(0.8f, fx.radius());

        switch (fx.kind()) {
            case MegumiFx.INK_POOL -> {
                int n = (int) Mth.clamp(16 + r * 10, 18, 56);
                for (int i = 0; i < n; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = rnd.nextDouble() * r * 1.15;
                    level.addParticle(i % 4 == 0 ? DUST_INDIGO : DUST_INK,
                        from.x + Math.cos(ang) * rad, from.y + 0.15, from.z + Math.sin(ang) * rad,
                        Math.cos(ang) * 0.08, 0.14 + rnd.nextDouble() * 0.25, Math.sin(ang) * 0.08);
                }
            }
            case MegumiFx.NUE_LIGHTNING -> {
                for (int i = 0; i < 36; i++) {
                    Vec3 d = randomUnit(rnd);
                    level.addParticle(i % 2 == 0 ? ParticleTypes.ELECTRIC_SPARK : DUST_LIGHTNING,
                        to.x + d.x * 0.6, to.y + d.y * 0.6, to.z + d.z * 0.6, d.x * 0.35, Math.abs(d.y) * 0.30, d.z * 0.35);
                }
            }
            case MegumiFx.ELEPHANT_WATER -> {
                for (int i = 0; i < 42; i++) {
                    Vec3 d = randomUnit(rnd);
                    level.addParticle(i % 2 == 0 ? ParticleTypes.SPLASH : DUST_WATER,
                        to.x + d.x * r, to.y + d.y * 0.6, to.z + d.z * r, d.x * 0.32, 0.22 + rnd.nextDouble() * 0.2, d.z * 0.32);
                }
            }
            case MegumiFx.SHADOW_STEP -> {
                for (int i = 0; i < 48; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = 0.4 + rnd.nextDouble() * r;
                    level.addParticle(i % 3 == 0 ? DUST_INDIGO : DUST_INK,
                        to.x + Math.cos(ang) * rad, to.y + 0.2 + rnd.nextDouble() * 1.5, to.z + Math.sin(ang) * rad,
                        Math.cos(ang) * 0.22, 0.12 + rnd.nextDouble() * 0.18, Math.sin(ang) * 0.22);
                }
            }
            case MegumiFx.DOG_CLAW -> {
                for (int i = 0; i < 40; i++) {
                    Vec3 d = randomUnit(rnd);
                    level.addParticle(i % 3 == 0 ? DUST_GOLD : DUST_INK,
                        to.x + d.x * 1.2, to.y + 0.6 + d.y * 0.9, to.z + d.z * 1.2, d.x * 0.28, d.y * 0.20, d.z * 0.28);
                }
            }
            case MegumiFx.SERPENT_ERUPT -> {
                for (int i = 0; i < 65; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = rnd.nextDouble() * r * 0.75;
                    level.addParticle(i % 3 == 0 ? DUST_INDIGO : (i % 5 == 0 ? ParticleTypes.SQUID_INK : DUST_INK),
                        from.x + Math.cos(ang) * rad, from.y + rnd.nextDouble() * 5.0, from.z + Math.sin(ang) * rad,
                        Math.cos(ang) * 0.18, 0.35 + rnd.nextDouble() * 0.55, Math.sin(ang) * 0.18);
                }
            }
            case MegumiFx.ELEPHANT_CRASH -> {
                for (int i = 0; i < 110; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double spd = 0.35 + rnd.nextDouble() * 0.75;
                    ParticleOptions opt = switch (i % 4) {
                        case 0 -> DUST_WATER;
                        case 1 -> ParticleTypes.SPLASH;
                        case 2 -> DUST_INK;
                        default -> ParticleTypes.CLOUD;
                    };
                    level.addParticle(opt, from.x + Math.cos(ang) * 1.2, from.y + 0.35, from.z + Math.sin(ang) * 1.2,
                        Math.cos(ang) * spd, 0.25 + rnd.nextDouble() * 0.45, Math.sin(ang) * spd);
                }
            }
            case MegumiFx.OX_CHARGE, MegumiFx.TIGER_REND -> {
                for (int i = 0; i < 38; i++) {
                    Vec3 d = randomUnit(rnd);
                    level.addParticle(i % 2 == 0 ? DUST_CRIMSON : DUST_INK,
                        from.x + d.x * 0.9, from.y + 0.6 + d.y * 0.7, from.z + d.z * 0.9, d.x * 0.30, 0.15 + d.y * 0.2, d.z * 0.30);
                }
            }
            case MegumiFx.RABBIT_MIST -> {
                for (int i = 0; i < 32; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = rnd.nextDouble() * r;
                    level.addParticle(i % 2 == 0 ? ParticleTypes.LARGE_SMOKE : DUST_INK,
                        from.x + Math.cos(ang) * rad, from.y + 0.3 + rnd.nextDouble() * 1.2, from.z + Math.sin(ang) * rad,
                        Math.cos(ang) * 0.08, 0.05, Math.sin(ang) * 0.08);
                }
            }
            case MegumiFx.MAHORAGA_DESCENT -> {
                for (int i = 0; i < 120; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = 1.0 + rnd.nextDouble() * Math.max(4.0, r);
                    ParticleOptions opt = switch (i % 4) {
                        case 0 -> DUST_GOLD;
                        case 1 -> ParticleTypes.END_ROD;
                        case 2 -> DUST_INK;
                        default -> DUST_INDIGO;
                    };
                    level.addParticle(opt, from.x + Math.cos(ang) * rad, from.y + 0.25 + rnd.nextDouble() * 6.0, from.z + Math.sin(ang) * rad,
                        Math.cos(ang) * 0.28, 0.22 + rnd.nextDouble() * 0.45, Math.sin(ang) * 0.28);
                }
            }
            default -> {}
        }
    }

    private static void emitTickParticles(ClientLevel level, ActiveFx a) {
        var rnd = level.random;
        if (a.fx.kind() == MegumiFx.DOMAIN_GARDEN) {
            Vec3 c = a.fx.from();
            double r = Math.max(8.0, a.fx.radius());
            for (int i = 0; i < 16; i++) {
                double ang = rnd.nextDouble() * Math.PI * 2;
                double dist = Math.sqrt(rnd.nextDouble()) * r;
                level.addParticle(i % 4 == 0 ? DUST_INDIGO : (i % 6 == 0 ? ParticleTypes.SQUID_INK : DUST_INK),
                    c.x + Math.cos(ang) * dist, c.y + 0.15 + rnd.nextDouble() * 0.6, c.z + Math.sin(ang) * dist,
                    0, 0.08 + rnd.nextDouble() * 0.12, 0);
            }
        } else if (a.fx.kind() == MegumiFx.DEER_SANCTUARY && (tick & 1) == 0) {
            Vec3 c = a.fx.from();
            double ang = tick * 0.25 + rnd.nextDouble() * Math.PI;
            double rad = 1.2 + rnd.nextDouble() * 2.2;
            level.addParticle(rnd.nextBoolean() ? DUST_EMERALD : ParticleTypes.END_ROD,
                c.x + Math.cos(ang) * rad, c.y + 0.1, c.z + Math.sin(ang) * rad, 0, 0.12, 0);
        } else if (a.fx.kind() == MegumiFx.MAHORAGA_DESCENT) {
            Vec3 c = a.fx.from();
            for (int i = 0; i < 8; i++) {
                double ang = rnd.nextDouble() * Math.PI * 2;
                double rad = 1.5 + rnd.nextDouble() * 5.0;
                level.addParticle(i % 2 == 0 ? DUST_GOLD : DUST_INK,
                    c.x + Math.cos(ang) * rad, c.y + rnd.nextDouble() * 12.0, c.z + Math.sin(ang) * rad, 0, 0.25, 0);
            }
        }
    }

    // ------------------------------------------------------------ 3D GLSL 渲染管线

    private static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || EFFECTS.isEmpty()) return;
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
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

            // Pass 1: 漆黑液态影渊地面（ten_shadows_ink, mode=0, 标准 Alpha 混合压暗地面！）
            RenderSystem.defaultBlendFunc();
            renderInkLayer(ps, cam, pt, time, false);

            // Pass 2: 立体喷涌影柱与暗影脊柱（ten_shadows_ink, mode=1, 标准 Alpha 混合）
            renderInkLayer(ps, cam, pt, time, true);

            // Pass 3: 高能元素层 —— 雷柱/水瀑/影爪/正能量结界/金黑法阵与冲击环（ten_shadows_energy, 加法辉光！）
            RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
            );
            renderEnergyLayer(ps, cam, pt, time);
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

    private static void renderInkLayer(PoseStack ps, Vec3 cam, float pt, float time, boolean pillars) {
        ShaderInstance shader = inkShader;
        boolean custom = shader != null && !shaderWarned;
        if (custom) {
            RenderSystem.setShader(() -> shader);
            var uTime = shader.getUniform("EffectTime");
            if (uTime != null) uTime.set(time);
            var uMode = shader.getUniform("EffectMode");
            if (uMode != null) uMode.set(pillars ? 1.0f : 0.0f);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
        }

        Matrix4f mat = ps.last().pose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, custom ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR);

        for (ActiveFx a : EFFECTS) {
            ShadowSystem.Fx fx = a.fx;
            float age = tick - a.startTick + pt;
            float t = Mth.clamp(age / Math.max(1f, fx.ticks()), 0f, 1f);
            float fade = (float) Math.pow(1f - t, 1.15);
            Vec3 c = fx.from();
            if (c.distanceToSqr(cam) > 150.0 * 150.0) continue;

            if (!pillars) {
                switch (fx.kind()) {
                    case MegumiFx.INK_POOL -> {
                        float rad = Math.max(1.2f, fx.radius() * 1.45f) * (0.45f + 0.55f * Mth.sin(t * (float) Math.PI));
                        drawInkDisk(buf, mat, c.add(0, 0.04, 0), rad, 0x3A68D8, 0.94f * fade, custom);
                    }
                    case MegumiFx.SHADOW_STEP -> {
                        float r1 = Math.max(2.0f, fx.radius() * 0.7f) * (0.5f + 0.5f * (float) Math.sqrt(t));
                        float r2 = Math.max(3.5f, fx.radius() * 1.15f) * (0.35f + 0.65f * (float) Math.sqrt(t));
                        drawInkDisk(buf, mat, c.add(0, 0.04, 0), r1, 0x4578FF, 0.90f * fade, custom);
                        drawInkDisk(buf, mat, fx.to().add(0, 0.05, 0), r2, 0x5A8BFF, 0.96f * fade, custom);
                    }
                    case MegumiFx.SERPENT_ERUPT -> {
                        float rad = Math.max(4.5f, fx.radius() * 1.1f) * (0.4f + 0.6f * (float) Math.sqrt(t));
                        drawInkDisk(buf, mat, c.add(0, 0.05, 0), rad, 0x7A42FF, 0.96f * fade, custom);
                    }
                    case MegumiFx.ELEPHANT_CRASH -> {
                        float rad = Math.max(6.0f, fx.radius() * 1.15f) * (0.3f + 0.7f * (float) Math.sqrt(t));
                        drawInkDisk(buf, mat, c.add(0, 0.05, 0), rad, 0x2FA8FF, 0.92f * fade, custom);
                        // 高空影渊裂隙（+12 格）
                        if (t < 0.55f) {
                            float skyFade = 1f - t / 0.55f;
                            drawInkDisk(buf, mat, c.add(0, 12.0, 0), 4.5f * (0.6f + 0.4f * skyFade), 0x4888FF, 0.92f * skyFade, custom);
                        }
                    }
                    case MegumiFx.RABBIT_MIST -> {
                        float rad = Math.max(3.0f, fx.radius()) * (0.4f + 0.75f * t);
                        drawInkDisk(buf, mat, c.add(0, 0.05, 0), rad, 0x5C708A, 0.85f * fade, custom);
                    }
                    case MegumiFx.DOMAIN_GARDEN -> {
                        // 嵌合暗翳庭：半径 22 格无边翻涌漆黑液态影海！
                        float domFade = t < 0.8f ? 1f : (1f - (t - 0.8f) / 0.2f);
                        float rad = Math.max(12.0f, fx.radius());
                        drawInkDisk(buf, mat, c.add(0, 0.06, 0), rad, 0x4E6CFF, 0.95f * domFade, custom);
                    }
                    case MegumiFx.MAHORAGA_DESCENT -> {
                        float rad = Math.max(6.5f, fx.radius() * 1.6f) * (0.35f + 0.65f * (float) Math.sqrt(t));
                        drawInkDisk(buf, mat, c.add(0, 0.06, 0), rad, 0xFFD24A, 0.96f * fade, custom);
                    }
                    default -> {}
                }
            } else {
                // 立体垂直喷涌影柱 / 暗影脊柱
                switch (fx.kind()) {
                    case MegumiFx.INK_POOL -> {
                        if (t < 0.75f) {
                            float pf = 1f - t / 0.75f;
                            float h = Math.max(3.5f, fx.radius() * 2.8f) * (0.35f + 0.65f * (float) Math.sqrt(t / 0.75f));
                            drawInkPillar(buf, mat, c, Math.max(0.75f, fx.radius() * 0.65f), h, 0x4E82FF, 0.88f * pf, 14, custom);
                        }
                    }
                    case MegumiFx.SERPENT_ERUPT -> {
                        float h = 11.5f * (0.25f + 0.75f * (float) Math.sqrt(Math.min(1f, t * 2.4f)));
                        drawInkPillar(buf, mat, c, 2.2f * (1f - t * 0.35f), h, 0x8A52FF, 0.94f * fade, 16, custom);
                    }
                    case MegumiFx.ELEPHANT_CRASH -> {
                        if (t < 0.45f) {
                            float pf = 1f - t / 0.45f;
                            drawInkPillar(buf, mat, c, 2.6f * (0.6f + 0.4f * pf), 12.2f, 0x389CFF, 0.85f * pf, 16, custom);
                        }
                    }
                    case MegumiFx.DOMAIN_GARDEN -> {
                        // 嵌合暗翳庭：四周 8 根高耸扭曲暗影脊柱
                        float domFade = t < 0.8f ? 1f : (1f - (t - 0.8f) / 0.2f);
                        double rad = Math.max(12.0, fx.radius()) * 0.88;
                        for (int i = 0; i < 8; i++) {
                            double ang = i * Math.PI * 0.25 + time * 0.03;
                            Vec3 base = c.add(Math.cos(ang) * rad, 0, Math.sin(ang) * rad);
                            drawInkPillar(buf, mat, base, 1.55f, 14.0f + (i % 2) * 3.0f, 0x4F72FF, 0.86f * domFade, 10, custom);
                        }
                    }
                    case MegumiFx.MAHORAGA_DESCENT -> {
                        // 魔虚罗降临：24 格冲天金黑神柱！
                        float h = 24.0f * (0.3f + 0.7f * (float) Math.sqrt(Math.min(1f, t * 2.5f)));
                        drawInkPillar(buf, mat, c, 2.8f * (1f - t * 0.4f), h, 0xFFCC44, 0.94f * fade, 18, custom);
                    }
                    default -> {}
                }
            }
        }

        BufferUploader.drawWithShader(buf.end());
    }

    private static void renderEnergyLayer(PoseStack ps, Vec3 cam, float pt, float time) {
        ShaderInstance shader = energyShader;
        boolean custom = shader != null && !shaderWarned;
        if (custom) {
            RenderSystem.setShader(() -> shader);
            var uTime = shader.getUniform("EffectTime");
            if (uTime != null) uTime.set(time);
            var uMode = shader.getUniform("EffectMode");
            if (uMode != null) uMode.set(0f);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
        }

        Matrix4f mat = ps.last().pose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, custom ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION_COLOR);

        for (ActiveFx a : EFFECTS) {
            ShadowSystem.Fx fx = a.fx;
            float age = tick - a.startTick + pt;
            float t = Mth.clamp(age / Math.max(1f, fx.ticks()), 0f, 1f);
            float fade = (float) Math.pow(1f - t, 1.35);
            Vec3 from = fx.from(), to = fx.to();
            if (from.distanceToSqr(cam) > 150.0 * 150.0) continue;

            switch (fx.kind()) {
                case MegumiFx.INK_POOL -> {
                    double r = Math.max(1.2, fx.radius() * 1.45) * (0.4 + 0.85 * Math.sqrt(t));
                    drawFlatRing(buf, mat, from.add(0, 0.08, 0), r, 0.14, 0x6AA2FF, 0.78f * fade, 32, custom);
                }
                case MegumiFx.NUE_LIGHTNING -> {
                    // 主苍白电紫雷柱 + 3 道枝状闪电 + 地面感电冲击环
                    int seed = (int) (a.startTick * 31 + (tick / 2) * 13);
                    drawLightning(buf, mat, from, to, cam, Math.max(0.24, fx.radius() * 1.6), 0.75, 0xD8E8FF, 0.96f * fade, seed, custom);
                    drawLightning(buf, mat, from, to, cam, Math.max(0.11, fx.radius() * 0.8), 1.35, 0x8F72FF, 0.88f * fade, seed + 97, custom);
                    Vec3 mid = from.lerp(to, 0.45);
                    for (int b = 0; b < 3; b++) {
                        double ang = b * 2.094 + seed;
                        Vec3 branchEnd = to.add(Math.cos(ang) * 2.4, 0.4, Math.sin(ang) * 2.4);
                        drawLightning(buf, mat, mid, branchEnd, cam, 0.10, 0.85, 0xB8D8FF, 0.76f * fade, seed + 17 * (b + 1), custom);
                    }
                    double r = 1.0 + 3.6 * Math.sqrt(t);
                    drawFlatRing(buf, mat, to.add(0, 0.12, 0), r, 0.22, 0xB8D4FF, 0.92f * fade, 32, custom);
                }
                case MegumiFx.ELEPHANT_WATER -> {
                    Vec3 delta = to.subtract(from);
                    if (delta.lengthSqr() > 0.05) {
                        Vec3 dir = delta.normalize();
                        Vec3 u = perp(dir), v = dir.cross(u).normalize();
                        double len = delta.length();
                        double wr = Math.max(0.32, fx.radius() * 0.85);
                        drawCylinder(buf, mat, from, dir, u, v, len, wr, 0x3CB8FF, 0.80f * fade, 12, custom);
                        drawCylinder(buf, mat, from, dir, u, v, len, wr * 0.45, 0xE6F8FF, 0.95f * fade, 10, custom);
                        for (double d = 2.0; d < len; d += 3.0) {
                            drawOrientedRing(buf, mat, from.add(dir.scale(d)), u, v, wr * (1.2 + t * 0.9), 0.16, 0x9CE2FF, 0.78f * fade, 20, custom);
                        }
                    }
                    double hitR = Math.max(1.8, fx.radius() * 2.4) * (0.3 + 0.9 * Math.sqrt(t));
                    drawFlatRing(buf, mat, to.add(0, 0.12, 0), hitR, 0.28, 0x5CC8FF, 0.88f * fade, 32, custom);
                }
                case MegumiFx.TOAD_TONGUE -> {
                    drawRibbon(buf, mat, from, to, cam, Math.max(0.14, fx.radius() * 1.4), 0xE64878, 0.92f * fade, custom);
                    drawFlatRing(buf, mat, to.add(0, 0.1, 0), 1.15 + 0.35 * Mth.sin(time * 4f), 0.14, 0xC83A6E, 0.82f * fade, 24, custom);
                }
                case MegumiFx.DEER_SANCTUARY -> {
                    double r = Math.max(1.5, fx.radius()) * (0.65 + 0.45 * t);
                    drawFlatRing(buf, mat, to.add(0, 0.15, 0), r, 0.22, 0x5CFFB2, 0.90f * fade, 36, custom);
                    drawFlatRing(buf, mat, to.add(0, 0.4 + t * 2.4, 0), r * 0.72, 0.14, 0xFFF2A8, 0.82f * fade, 32, custom);
                    drawRibbon(buf, mat, from, to, cam, 0.18, 0x7CFFBE, 0.75f * fade, custom);
                }
                case MegumiFx.SHADOW_STEP -> {
                    drawRibbon(buf, mat, from.add(0, 0.8, 0), to.add(0, 0.8, 0), cam, 0.42 * fade, 0x5C94FF, 0.90f * fade, custom);
                    double r = Math.max(3.5, fx.radius()) * (0.25 + 0.95 * Math.sqrt(t));
                    drawFlatRing(buf, mat, to.add(0, 0.14, 0), r, 0.28, 0x6EA4FF, 0.92f * fade, 36, custom);
                    // 8 道放射黑蓝影刺
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI * 0.25 + 0.2;
                        Vec3 tip = to.add(Math.cos(ang) * r * 1.15, 1.8 * (1f - t * 0.4f), Math.sin(ang) * r * 1.15);
                        drawRibbon(buf, mat, to.add(0, 0.2, 0), tip, cam, 0.24 * fade, 0x88B8FF, 0.88f * fade, custom);
                    }
                }
                case MegumiFx.DOG_CLAW -> {
                    // 3 道巨型弧形黑金立体撕裂爪痕
                    Vec3 dir = to.subtract(from);
                    Vec3 forward = dir.lengthSqr() > 1e-4 ? dir.normalize() : new Vec3(0, 0, 1);
                    Vec3 right = perp(forward), up = forward.cross(right).normalize();
                    double arcR = Math.max(2.6, fx.radius());
                    for (int c = -1; c <= 1; c++) {
                        Vec3 offset = up.scale(c * 0.55);
                        Vec3 prev = null;
                        for (int s = 0; s <= 10; s++) {
                            float f = s / 10f;
                            double a0 = (f - 0.5) * 1.9 + c * 0.12;
                            Vec3 p = to.add(offset).add(forward.scale(Math.cos(a0) * arcR * 0.7)).add(right.scale(Math.sin(a0) * arcR));
                            if (prev != null) {
                                float env = Mth.sin(f * (float) Math.PI);
                                drawRibbon(buf, mat, prev, p, cam, 0.26 * env * fade, c == 0 ? 0xFFE690 : 0x7A9CFF, 0.95f * fade, custom);
                            }
                            prev = p;
                        }
                    }
                }
                case MegumiFx.SERPENT_ERUPT -> {
                    double r = Math.max(4.5, fx.radius()) * (0.25 + 0.95 * Math.sqrt(t));
                    drawFlatRing(buf, mat, from.add(0, 0.15, 0), r, 0.30, 0x9C68FF, 0.92f * fade, 40, custom);
                    // 6 道向上盘旋的紫黑影锁链环
                    for (int k = 0; k < 6; k++) {
                        double y = 0.8 + k * 1.65 + t * 2.2;
                        drawFlatRing(buf, mat, from.add(0, y, 0), 2.4 + (k % 2) * 0.6, 0.16, k % 2 == 0 ? 0xB882FF : 0x628CFF, 0.82f * fade, 28, custom);
                    }
                }
                case MegumiFx.ELEPHANT_CRASH -> {
                    // 3 层震地水瀑巨浪冲击波 + 12 道放射水瀑光柱
                    double r = Math.max(8.0, fx.radius()) * (0.18 + 1.05 * Math.sqrt(t));
                    drawFlatRing(buf, mat, from.add(0, 0.18, 0), r, 0.45, 0x48C4FF, 0.96f * fade, 48, custom);
                    drawFlatRing(buf, mat, from.add(0, 0.45 + t * 2.5, 0), r * 0.78, 0.30, 0xE6F8FF, 0.90f * fade, 44, custom);
                    drawFlatRing(buf, mat, from.add(0, 0.12, 0), r * 1.15, 0.22, 0x557CFF, 0.75f * fade, 48, custom);
                    for (int i = 0; i < 12; i++) {
                        double ang = i * Math.PI / 6.0 + time * 0.2;
                        Vec3 base = from.add(Math.cos(ang) * r * 0.45, 0.1, Math.sin(ang) * r * 0.45);
                        Vec3 tip = from.add(Math.cos(ang) * r * 0.95, 4.5 * (1f - t * 0.5f), Math.sin(ang) * r * 0.95);
                        drawRibbon(buf, mat, base, tip, cam, 0.36 * fade, i % 2 == 0 ? 0x8CE2FF : 0xFFFFFF, 0.88f * fade, custom);
                    }
                }
                case MegumiFx.OX_CHARGE -> {
                    Vec3 dir = to.subtract(from);
                    Vec3 forward = dir.lengthSqr() > 1e-4 ? dir.normalize() : new Vec3(0, 0, 1);
                    Vec3 u = perp(forward), v = forward.cross(u).normalize();
                    drawOrientedRing(buf, mat, from.add(0, 1.0, 0), u, v, 1.8 + t * 2.6, 0.26, 0xFF3A48, 0.94f * fade, 28, custom);
                    drawFlatRing(buf, mat, from.add(0, 0.14, 0), 2.0 + t * 3.8, 0.24, 0xFF6A52, 0.86f * fade, 32, custom);
                }
                case MegumiFx.TIGER_REND -> {
                    Vec3 dir = to.subtract(from);
                    Vec3 forward = dir.lengthSqr() > 1e-4 ? dir.normalize() : new Vec3(0, 0, 1);
                    Vec3 right = perp(forward);
                    double len = Math.max(3.2, fx.radius());
                    drawRibbon(buf, mat, from.add(right.scale(-len * 0.6)).add(0, 2.2, 0), to.add(right.scale(len * 0.6)).add(0, 0.2, 0), cam, 0.35 * fade, 0xFF3B48, 0.95f * fade, custom);
                    drawRibbon(buf, mat, from.add(right.scale(len * 0.6)).add(0, 2.2, 0), to.add(right.scale(-len * 0.6)).add(0, 0.2, 0), cam, 0.35 * fade, 0xFFD488, 0.92f * fade, custom);
                    drawFlatRing(buf, mat, to.add(0, 0.15, 0), 1.5 + t * len, 0.22, 0xFF4252, 0.82f * fade, 32, custom);
                }
                case MegumiFx.DOMAIN_GARDEN -> {
                    float domFade = t < 0.8f ? 1f : (1f - (t - 0.8f) / 0.2f);
                    double rad = Math.max(12.0, fx.radius());
                    drawFlatRing(buf, mat, from.add(0, 0.18, 0), rad, 0.38, 0x5E82FF, 0.82f * domFade, 56, custom);
                    drawFlatRing(buf, mat, from.add(0, 0.22, 0), rad * (0.35 + 0.65 * ((time * 0.35f) % 1.0f)), 0.22, 0x90A8FF, 0.55f * domFade, 44, custom);
                }
                case MegumiFx.MAHORAGA_DESCENT -> {
                    // 八握剑金黑法阵双层巨环 + 8 道立体神光射线！
                    double r = Math.max(6.0, fx.radius() * 2.2) * (0.3 + 0.85 * Math.sqrt(t));
                    drawFlatRing(buf, mat, from.add(0, 0.22, 0), r, 0.42, 0xFFD858, 0.96f * fade, 48, custom);
                    drawFlatRing(buf, mat, from.add(0, 0.25, 0), r * 0.68, 0.26, 0xFFF6D0, 0.92f * fade, 40, custom);
                    drawFlatRing(buf, mat, from.add(0, 4.5 + t * 5.0, 0), r * 0.52, 0.22, 0xFFD040, 0.86f * fade, 36, custom);
                    // 8 根法轮辐条（八握剑意象）
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI * 0.25 + time * 0.55;
                        Vec3 rim = from.add(Math.cos(ang) * r, 0.24, Math.sin(ang) * r);
                        drawRibbon(buf, mat, from.add(0, 0.24, 0), rim, cam, 0.22 * fade, 0xFFE278, 0.90f * fade, custom);
                        Vec3 sky = from.add(Math.cos(ang) * r * 0.45, 18.0 * (0.4 + 0.6 * t), Math.sin(ang) * r * 0.45);
                        drawRibbon(buf, mat, from.add(Math.cos(ang) * 1.4, 0.2, Math.sin(ang) * 1.4), sky, cam, 0.28 * fade, 0xFFF2B0, 0.84f * fade, custom);
                    }
                }
                default -> {}
            }
        }

        BufferUploader.drawWithShader(buf.end());
    }

    // ------------------------------------------------------------ 几何原语

    private static void drawInkDisk(BufferBuilder buf, Matrix4f mat, Vec3 center, float radius, int rimRgb, float alpha, boolean custom) {
        if (radius <= 0.05f || alpha <= 0.01f) return;
        float r = ((rimRgb >> 16) & 255) / 255f;
        float g = ((rimRgb >> 8) & 255) / 255f;
        float b = (rimRgb & 255) / 255f;
        float x0 = (float) center.x - radius, x1 = (float) center.x + radius;
        float z0 = (float) center.z - radius, z1 = (float) center.z + radius;
        float y = (float) center.y;
        if (custom) {
            buf.vertex(mat, x0, y, z0).color(r, g, b, alpha).uv(0f, 0f).endVertex();
            buf.vertex(mat, x0, y, z1).color(r, g, b, alpha).uv(0f, 1f).endVertex();
            buf.vertex(mat, x1, y, z1).color(r, g, b, alpha).uv(1f, 1f).endVertex();
            buf.vertex(mat, x1, y, z0).color(r, g, b, alpha).uv(1f, 0f).endVertex();
        } else {
            buf.vertex(mat, x0, y, z0).color(0.03f, 0.03f, 0.06f, alpha * 0.8f).endVertex();
            buf.vertex(mat, x0, y, z1).color(0.03f, 0.03f, 0.06f, alpha * 0.8f).endVertex();
            buf.vertex(mat, x1, y, z1).color(0.03f, 0.03f, 0.06f, alpha * 0.8f).endVertex();
            buf.vertex(mat, x1, y, z0).color(0.03f, 0.03f, 0.06f, alpha * 0.8f).endVertex();
        }
    }

    private static void drawInkPillar(BufferBuilder buf, Matrix4f mat, Vec3 base, float radius, float height, int rimRgb, float alpha, int segs, boolean custom) {
        if (radius <= 0.05f || height <= 0.1f || alpha <= 0.01f) return;
        float r = ((rimRgb >> 16) & 255) / 255f;
        float g = ((rimRgb >> 8) & 255) / 255f;
        float b = (rimRgb & 255) / 255f;
        float topR = radius * 0.55f;
        for (int i = 0; i < segs; i++) {
            float u0 = (float) i / segs, u1 = (float) (i + 1) / segs;
            double a0 = u0 * Math.PI * 2.0, a1 = u1 * Math.PI * 2.0;
            float bx0 = (float) (base.x + Math.cos(a0) * radius), bz0 = (float) (base.z + Math.sin(a0) * radius);
            float bx1 = (float) (base.x + Math.cos(a1) * radius), bz1 = (float) (base.z + Math.sin(a1) * radius);
            float tx0 = (float) (base.x + Math.cos(a0) * topR), tz0 = (float) (base.z + Math.sin(a0) * topR);
            float tx1 = (float) (base.x + Math.cos(a1) * topR), tz1 = (float) (base.z + Math.sin(a1) * topR);
            float y0 = (float) base.y, y1 = (float) base.y + height;
            if (custom) {
                buf.vertex(mat, bx0, y0, bz0).color(r, g, b, alpha).uv(u0, 0f).endVertex();
                buf.vertex(mat, bx1, y0, bz1).color(r, g, b, alpha).uv(u1, 0f).endVertex();
                buf.vertex(mat, tx1, y1, tz1).color(r, g, b, alpha).uv(u1, 1f).endVertex();
                buf.vertex(mat, tx0, y1, tz0).color(r, g, b, alpha).uv(u0, 1f).endVertex();
            } else {
                buf.vertex(mat, bx0, y0, bz0).color(0.04f, 0.05f, 0.10f, alpha * 0.7f).endVertex();
                buf.vertex(mat, bx1, y0, bz1).color(0.04f, 0.05f, 0.10f, alpha * 0.7f).endVertex();
                buf.vertex(mat, tx1, y1, tz1).color(0.04f, 0.05f, 0.10f, 0.0f).endVertex();
                buf.vertex(mat, tx0, y1, tz0).color(0.04f, 0.05f, 0.10f, 0.0f).endVertex();
            }
        }
    }

    private static void drawFlatRing(BufferBuilder buf, Matrix4f mat, Vec3 center, double radius, double halfW, int rgb, float alpha, int segs, boolean custom) {
        drawOrientedRing(buf, mat, center, new Vec3(1, 0, 0), new Vec3(0, 0, 1), radius, halfW, rgb, alpha, segs, custom);
    }

    private static void drawOrientedRing(BufferBuilder buf, Matrix4f mat, Vec3 center, Vec3 u, Vec3 v, double radius, double halfW, int rgb, float alpha, int segs, boolean custom) {
        if (alpha <= 0.01f || radius <= 0.02) return;
        double r0 = Math.max(0.01, radius - halfW), r1 = radius + halfW;
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0 / segs, a1 = (i + 1) * Math.PI * 2.0 / segs;
            Vec3 d0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0)));
            Vec3 d1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
            energyQuad(buf, mat, center.add(d0.scale(r0)), center.add(d0.scale(r1)), center.add(d1.scale(r1)), center.add(d1.scale(r0)),
                (float) i / segs, (float) (i + 1) / segs, rgb, alpha, custom);
        }
    }

    private static void drawCylinder(BufferBuilder buf, Matrix4f mat, Vec3 from, Vec3 dir, Vec3 u, Vec3 v, double len, double rad, int rgb, float alpha, int segs, boolean custom) {
        Vec3 to = from.add(dir.scale(len));
        for (int i = 0; i < segs; i++) {
            double a0 = i * Math.PI * 2.0 / segs, a1 = (i + 1) * Math.PI * 2.0 / segs;
            Vec3 o0 = u.scale(Math.cos(a0) * rad).add(v.scale(Math.sin(a0) * rad));
            Vec3 o1 = u.scale(Math.cos(a1) * rad).add(v.scale(Math.sin(a1) * rad));
            energyQuad(buf, mat, from.add(o0), from.add(o1), to.add(o1), to.add(o0), 0f, 1f, rgb, alpha, custom);
        }
    }

    private static void drawLightning(BufferBuilder buf, Matrix4f mat, Vec3 start, Vec3 end, Vec3 cam, double halfW, double jitter, int rgb, float alpha, int seed, boolean custom) {
        int segs = 8;
        Vec3 delta = end.subtract(start);
        if (delta.lengthSqr() < 1e-4) return;
        Vec3 dir = delta.normalize(), u = perp(dir), v = dir.cross(u).normalize();
        Vec3 prev = start;
        for (int i = 1; i <= segs; i++) {
            float f = (float) i / segs;
            Vec3 cur = start.add(delta.scale(f));
            if (i < segs) {
                cur = cur.add(u.scale((hash(seed + i * 19) - 0.5) * 2.0 * jitter))
                         .add(v.scale((hash(seed + i * 37 + 5) - 0.5) * 2.0 * jitter));
            }
            drawRibbon(buf, mat, prev, cur, cam, halfW, rgb, alpha, custom);
            prev = cur;
        }
    }

    private static void drawRibbon(BufferBuilder buf, Matrix4f mat, Vec3 a, Vec3 b, Vec3 cam, double halfW, int rgb, float alpha, boolean custom) {
        Vec3 seg = b.subtract(a);
        if (seg.lengthSqr() < 1e-6) return;
        Vec3 view = cam.subtract(a.add(b).scale(0.5));
        if (view.lengthSqr() < 1e-6) return;
        Vec3 side = seg.cross(view);
        if (side.lengthSqr() < 1e-6) return;
        side = side.normalize().scale(halfW);
        energyQuad(buf, mat, a.subtract(side), a.add(side), b.add(side), b.subtract(side), 0f, 1f, rgb, alpha, custom);
    }

    private static void energyQuad(BufferBuilder buf, Matrix4f mat, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float u0, float u1, int rgb, float alpha, boolean custom) {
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
