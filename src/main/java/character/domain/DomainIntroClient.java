package character.domain;

import cn.blockforge.generated.nnnnr1201forge2.DomainWorldRenderer;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import cn.blockforge.generated.nnnnr1201forge2.ObserverClient;
import cn.blockforge.generated.nnnnr1201forge2.PhotonFx;
import cn.blockforge.generated.nnnnr1201forge2.ScreenSeverance;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Vector3f;

/**
 * 全角色领域通用的前摇与展开瞬间演出客户端模块（复用宿傩「伏魔御厨子」同款电影级前摇与字幕/屏幕红框表现）。
 *
 * <p>只负责结印蓄势与展开瞬间 74 刻的镜头/字幕/屏幕红框/黑边/空间斜切/冲击波表现，
 * **绝不覆盖任何角色领域自身的专属天空、雾色或地形渲染**。</p>
 *
 * <p>由 {@code ClientBootstrap} 手工注册到游戏总线，禁止加 {@code @Mod.EventBusSubscriber}。</p>
 */
public final class DomainIntroClient {
    private record Palette(int primary, int dark, int accent, int flash) {}

    private static final Map<Integer, DustParticleOptions> PRIMARY_DUST = new HashMap<>();
    private static final Map<Integer, DustParticleOptions> DARK_DUST = new HashMap<>();

    private static Palette palette(int code) {
        return switch (code) {
            case DomainSealManager.CODE_VOID -> new Palette(0x3BA6FF, 0x0A256E, 0x9BE7FF, 0xD8F2FF);       // 五条悟：虚空电光蓝
            case DomainSealManager.CODE_JOGO -> new Palette(0xFF5A18, 0x7A1504, 0xFFB04A, 0xFFE3C8);       // 漏壶：熔岩炽橙红
            case DomainSealManager.CODE_HAKARI -> new Palette(0xFFB82E, 0x7A3D06, 0xFFE87A, 0xFFF3CC);     // 秤金次：赌场霓虹金
            case DomainSealManager.CODE_YUKI -> new Palette(0xA855FF, 0x3B0C75, 0xE2BAFF, 0xF0E0FF);       // 九十九由基：星海紫罗兰
            case DomainSealManager.CODE_HIGURUMA -> new Palette(0xE0A838, 0x543808, 0xFFF0B2, 0xFFF4D6);   // 日车宽见：法庭琥珀金
            case DomainSealManager.CODE_YUTA -> new Palette(0xC84BFF, 0x4A0C6B, 0xF5B8FF, 0xF6DCFF);       // 乙骨忧太：纯爱深紫
            case DomainSealManager.CODE_NAOYA -> new Palette(0xFF729F, 0x6E1233, 0xFFD0E0, 0xFFE8F0);      // 禅院直哉：时胞绯粉
            case DomainSealManager.CODE_RYU -> new Palette(0xFF6B3D, 0x731810, 0xFFD178, 0xFFE6D4);        // 石流龙：晚霞绯橙
            case DomainSealManager.CODE_URAUME -> new Palette(0x5CE1FF, 0x0C4A6E, 0xD6F8FF, 0xE8FBFF);     // 里梅：霜天冰蓝
            case DomainSealManager.CODE_BLOOD -> new Palette(0xD91636, 0x6E0414, 0xFF6B7F, 0xFFD8DE);      // 胀相/赤血：凝血深红
            case DomainSealManager.CODE_MAHITO -> new Palette(0x7C6BFF, 0x261B66, 0xC2BCFF, 0xE3E0FF);     // 真人：灵魂诡紫
            case DomainSealManager.CODE_KURISU -> new Palette(0xFFD24A, 0x704C08, 0xFFF4B8, 0xFFF8DB);     // 来栖华：天国圣金
            case DomainSealManager.CODE_IWATE -> new Palette(0xFF8C42, 0x6E2708, 0xFFD4A8, 0xFFEAD6);      // 虎杖：岩手炽橙
            default -> new Palette(0xE61428, 0x8F0516, 0xFF6876, 0xFFD8D4);                                // 通用/宿傩：猩红
        };
    }

    private static DustParticleOptions dustFor(int code, boolean dark) {
        Map<Integer, DustParticleOptions> cache = dark ? DARK_DUST : PRIMARY_DUST;
        return cache.computeIfAbsent(code, c -> {
            Palette pal = palette(c);
            int rgb = dark ? pal.dark : pal.primary;
            float r = ((rgb >> 16) & 255) / 255f;
            float g = ((rgb >> 8) & 255) / 255f;
            float b = (rgb & 255) / 255f;
            return new DustParticleOptions(new Vector3f(r, g, b), dark ? 1.50f : 1.30f);
        });
    }

    private static final class SealVisual {
        final int owner;
        Vec3 center;
        final long born;
        final int freezeTicks;
        final int openTicks;
        final int code;
        boolean stillEye;
        long stillEyeAt;

        SealVisual(int owner, Vec3 center, long born, int freezeTicks, int openTicks, int code) {
            this.owner = owner;
            this.center = center;
            this.born = born;
            this.freezeTicks = Math.max(1, freezeTicks);
            this.openTicks = Math.max(freezeTicks + 1, openTicks);
            this.code = code;
        }
    }

    private static final class BurstVisual {
        final int owner;
        final Vec3 center;
        final long born;
        final int life;
        final int code;

        BurstVisual(int owner, Vec3 center, long born, int life, int code) {
            this.owner = owner;
            this.center = center;
            this.born = born;
            this.life = Math.max(20, life);
            this.code = code;
        }
    }

    private record Spare(PhotonFx.Handle handle, long end) {}

    private static final Map<Integer, SealVisual> SEALS = new HashMap<>();
    private static final Map<Integer, BurstVisual> BURSTS = new HashMap<>();
    private static final List<Spare> SPARES = new ArrayList<>();
    private static final Random RNG = new Random();

    private static Object world;
    private static long tick;

    private static long shakeUntil;
    private static float shakeAmp;
    private static int shakeDur = 1;
    private static long flashUntil;
    private static int flashDur = 1;
    private static int flashRgb = 0xFFD8D4;
    private static long severanceUntil;
    private static int severanceDur = 7;
    private static float severanceAngle = 22f;
    private static double fovCurrentOffset;
    private static double fovKick;

    public static void clear() {
        SEALS.clear();
        BURSTS.clear();
        for (Spare s : SPARES) PhotonFx.stop(s.handle);
        SPARES.clear();
        world = null;
        tick = 0L;
        shakeUntil = 0L;
        shakeAmp = 0f;
        shakeDur = 1;
        flashUntil = 0L;
        flashDur = 1;
        flashRgb = 0xFFD8D4;
        severanceUntil = 0L;
        fovCurrentOffset = 0.0;
        fovKick = 0.0;
    }

    private static void addSpare(PhotonFx.Handle h, int life) {
        if (h != null && SPARES.size() < 48) SPARES.add(new Spare(h, tick + life + 2));
    }

    private static void triggerShake(float amp, int ticks) {
        if (ticks <= 0 || amp <= 0f) return;
        float rem = tick < shakeUntil ? shakeAmp * Math.max(0f, (shakeUntil - tick) / (float) Math.max(1, shakeDur)) : 0f;
        if (amp >= rem * 0.85f) {
            shakeAmp = Math.min(3.0f, Math.max(amp, rem));
            shakeDur = Math.max(1, ticks);
            shakeUntil = Math.max(shakeUntil, tick + ticks);
        }
    }

    public static void receive(Network.Effect e) {
        if (e.kind() == DomainSealManager.FX_SEAL_POSE) {
            cn.blockforge.generated.nnnnr1201forge2.CastHands.receive(e);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var player = mc.player;
        int code = (int) e.seed();
        Palette pal = palette(code);

        switch (e.kind()) {
            case DomainSealManager.FX_SEAL_START -> {
                BURSTS.remove(e.owner());
                SEALS.put(e.owner(), new SealVisual(
                    e.owner(), e.position(), tick,
                    Math.max(20, (int) e.size()), Math.max(40, e.life()), code
                ));
                if (player != null && player.position().distanceToSqr(e.position()) <= 80.0 * 80.0) {
                    triggerShake(0.42f, 8);
                    if (PhotonFx.ready()) {
                        addSpare(PhotonFx.ring(e.position().add(0, 0.16, 0), 3.4, 0.18, 0xCC000000 | pal.primary, 0xFF000000 | pal.dark, 36, 16, 20), 26);
                    }
                }
            }
            case DomainSealManager.FX_SEAL_EYE -> {
                SealVisual s = SEALS.get(e.owner());
                if (s == null) {
                    int rem = Math.max(10, e.life());
                    s = new SealVisual(e.owner(), e.position(), tick - 60, 60, 60 + rem, code);
                    SEALS.put(e.owner(), s);
                }
                s.center = e.position();
                s.stillEye = true;
                s.stillEyeAt = tick;
                if (player != null && player.position().distanceToSqr(e.position()) <= 80.0 * 80.0) {
                    triggerShake(0.55f, 10);
                    if (PhotonFx.ready()) {
                        addSpare(PhotonFx.blobsSoft(e.position().add(0, 1.2, 0), 8.5, 0.24, 0.50, 0xAA000000 | pal.dark, -2.2, 0, 26, 14, 10), 22);
                    }
                }
            }
            case DomainSealManager.FX_SEAL_CANCEL -> {
                SEALS.remove(e.owner());
            }
            case DomainSealManager.FX_DOMAIN_BURST -> {
                SEALS.remove(e.owner());
                if (DomainWorldRenderer.clashing(e.owner())) return;
                BURSTS.put(e.owner(), new BurstVisual(e.owner(), e.position(), tick, Math.max(40, e.life()), code));
                if (player != null && player.position().distanceToSqr(e.position()) <= 96.0 * 96.0) {
                    triggerShake(2.35f, 22);
                    fovKick = 16.5;
                    flashDur = 9;
                    flashRgb = pal.flash;
                    flashUntil = tick + flashDur;
                    severanceDur = 7;
                    severanceUntil = tick + severanceDur;
                    severanceAngle = 16f + RNG.nextFloat() * 32f;
                    if (PhotonFx.ready()) {
                        addSpare(PhotonFx.shockwave(e.position().add(0, 0.8, 0), 0xFF000000 | pal.flash, 24f, 16), 24);
                        addSpare(PhotonFx.shockwave(e.position().add(0, 1.0, 0), 0xEE000000 | pal.primary, 46f, 24), 32);
                    }
                }
            }
            default -> {}
        }
    }

    /** 供客户端查询某玩家是否正处于通用领域结印前摇表现中。 */
    public static boolean hasSealVisual(int ownerId) {
        return SEALS.containsKey(ownerId);
    }

    /** 供 CastHands 使用：任何领域结印期与展开瞬间的手势能量微颤。 */
    public static double sealHandTremor(int ownerId, float partial) {
        SealVisual s = SEALS.get(ownerId);
        if (s != null) {
            double age = Math.max(0.0, tick - s.born + partial);
            double p = Math.min(1.0, age / s.openTicks);
            double base = p * p * 0.017;
            if (s.stillEye) base *= 1.65;
            return Math.sin((tick + partial) * 3.7) * base;
        }
        BurstVisual b = BURSTS.get(ownerId);
        if (b != null) {
            double since = tick - b.born + partial;
            if (since >= 0.0 && since < 14.0) {
                return Math.sin(since * 4.5) * 0.028 * (1.0 - since / 14.0);
            }
        }
        return 0.0;
    }

    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) {
            clear();
            world = mc.level;
        }
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        tick++;

        SPARES.removeIf(s -> {
            if (tick >= s.end) {
                PhotonFx.stop(s.handle);
                return true;
            }
            return false;
        });
        SEALS.values().removeIf(s -> tick - s.born > s.openTicks + 25);
        BURSTS.values().removeIf(b -> tick - b.born >= b.life);

        var player = mc.player;
        double desiredFov = 0.0;
        for (SealVisual s : SEALS.values()) {
            Entity caster = mc.level.getEntity(s.owner);
            if (caster != null) s.center = caster.position();
            long age = tick - s.born;
            double p = Math.min(1.0, age / (double) s.openTicks);
            if (player.position().distanceToSqr(s.center) <= 64.0 * 64.0) {
                double compress = s.stillEye ? -14.0 : -10.5 * (p * p);
                desiredFov = Math.min(desiredFov, compress);
                if (age >= 32 && age % 8 == 0) {
                    triggerShake((float) (0.16 + 0.30 * p), 6);
                }
            }
            int dustN = s.stillEye ? 8 : 4;
            double ringR = s.stillEye ? 2.2 + (1.0 - Math.min(1.0, (tick - s.stillEyeAt) / 20.0)) * 4.5 : 5.2 - p * 3.0;
            for (int i = 0; i < dustN; i++) {
                double a = tick * 0.28 + i * (Math.PI * 2.0 / dustN) + RNG.nextDouble() * 0.3;
                double x = s.center.x + Math.cos(a) * ringR;
                double y = s.center.y + 0.2 + RNG.nextDouble() * 2.2;
                double z = s.center.z + Math.sin(a) * ringR;
                Vec3 in = s.center.add(0, 1.1, 0).subtract(x, y, z).scale(0.10);
                mc.level.addParticle(dustFor(s.code, i % 3 == 0), x, y, z, in.x, in.y + 0.03, in.z);
            }
        }

        fovCurrentOffset += (desiredFov - fovCurrentOffset) * 0.18;
        fovKick *= 0.80;
        if (Math.abs(fovCurrentOffset) < 0.02) fovCurrentOffset = 0.0;
        if (Math.abs(fovKick) < 0.02) fovKick = 0.0;
    }

    public static void applyCamera(ViewportEvent.ComputeCameraAngles e) {
        if (tick >= shakeUntil || shakeAmp <= 0.001f) return;
        float rem = Math.max(0f, (shakeUntil - tick - (float) e.getPartialTick()) / Math.max(1f, shakeDur));
        float env = rem * rem;
        double phase = tick + e.getPartialTick();
        e.setRoll(e.getRoll() + (float) (Math.sin(phase * 2.85) * 1.0 + Math.cos(phase * 4.2) * 0.38) * shakeAmp * env);
        e.setPitch(e.getPitch() + (float) (Math.cos(phase * 2.35) * 0.72 + Math.sin(phase * 3.8) * 0.28) * shakeAmp * env);
        e.setYaw(e.getYaw() + (float) (Math.sin(phase * 3.10) * 0.44) * shakeAmp * env);
    }

    public static void applyFov(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov()) return;
        double delta = fovCurrentOffset + fovKick;
        if (Math.abs(delta) < 0.05) return;
        e.setFOV(Math.max(30.0, Math.min(135.0, e.getFOV() + delta)));
    }

    @SubscribeEvent
    public static void renderGuiPre(RenderGuiEvent.Pre e) {
        if (ObserverClient.active()) return;
        if (tick < severanceUntil) {
            float rem = Math.max(0f, (severanceUntil - tick - e.getPartialTick()) / Math.max(1f, severanceDur));
            if (rem > 0.01f) {
                ScreenSeverance.draw(e.getGuiGraphics(), severanceAngle, rem);
            }
        }
    }

    @SubscribeEvent
    public static void renderGuiPost(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || ObserverClient.active()) return;
        if (SEALS.isEmpty() && BURSTS.isEmpty() && tick >= flashUntil) return;

        GuiGraphics g = e.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        float partial = e.getPartialTick();
        Vec3 pos = mc.player.position();

        // ① 结印蓄势阶段：电影上下黑边 + 角色领域主题色屏幕框与暗角 + 临界停顿字幕 + 临爆压暗
        SealVisual nearSeal = null;
        for (SealVisual s : SEALS.values()) {
            if (pos.distanceToSqr(s.center) <= 72.0 * 72.0) { nearSeal = s; break; }
        }
        if (nearSeal != null) {
            Palette pal = palette(nearSeal.code);
            float age = tick - nearSeal.born + partial;
            float p = Math.min(1f, Math.max(0f, age / nearSeal.openTicks));
            int barH = (int) (h * 0.075f * Math.min(1f, p * 1.4f));
            int barAlpha = (int) (205 * Math.min(1f, p * 1.3f));
            if (barH > 0) {
                g.fill(0, 0, w, barH, (barAlpha << 24) | 0x050206);
                g.fill(0, h - barH, w, h, (barAlpha << 24) | 0x050206);
            }
            float beat = (float) (0.5 + 0.5 * Math.sin(age * (nearSeal.stillEye ? 0.55 : 0.30)));
            int vigBase = (int) (36 + 78 * p + 28 * beat * p);
            drawThemeFrame(g, w, h, vigBase, (int) (130 * p + 60 * beat * p), pal);

            // 临爆前 4 刻压暗蓄势
            if (age >= nearSeal.openTicks - 4f) {
                float snap = Math.min(1f, (age - (nearSeal.openTicks - 4f)) / 4f);
                g.fill(0, 0, w, h, ((int) (95 * snap) << 24) | 0x040206);
            }
            if (age >= nearSeal.openTicks * 0.42f) {
                float ta = Math.min(1f, (age - nearSeal.openTicks * 0.42f) / 12f);
                int col = ((int) (230 * ta) << 24) | 0xFFF4F8;
                int shadow = ((int) (215 * ta) << 24) | pal.dark;
                int chantY = (int) (h * 0.28f) + 4;
                var pose = g.pose();
                pose.pushPose();
                pose.translate(w * 0.5f, chantY, 0f);
                float sc = nearSeal.stillEye ? 1.38f : 1.18f;
                pose.scale(sc, sc, 1f);
                String text = nearSeal.stillEye ? "领  域  展  开  ·  临  界" : "领  域  展  开  ……";
                g.drawCenteredString(mc.font, text, 1, 1, shadow);
                g.drawCenteredString(mc.font, text, 0, 0, col);
                pose.popPose();
            }
        }

        // ② 展开爆点阶段（0..74 刻）：主题色屏幕框爆亮后平滑退散 + 电影黑边 + 巨幅「领 域 展 开」与各领域专属副标题
        BurstVisual nearBurst = null;
        for (BurstVisual b : BURSTS.values()) {
            if (DomainWorldRenderer.clashing(b.owner)) continue;
            if (pos.distanceToSqr(b.center) <= 96.0 * 96.0) { nearBurst = b; break; }
        }
        if (nearBurst != null) {
            Palette pal = palette(nearBurst.code);
            float since = tick - nearBurst.born + partial;
            if (since >= 0f && since < nearBurst.life) {
                float barEnv = since < 46f ? 1f : Math.max(0f, 1f - (since - 46f) / 24f);
                int barH = (int) (h * 0.082f * barEnv);
                if (barH > 0) {
                    int ba = (int) (215 * barEnv);
                    g.fill(0, 0, w, barH, (ba << 24) | 0x050206);
                    g.fill(0, h - barH, w, h, (ba << 24) | 0x050206);
                }

                // 展开瞬间强主题色屏幕框（0..60 刻平滑消散，不遮挡各领域自身内部世界）
                if (since < 60f) {
                    float fEnv = 1f - (since / 60f);
                    drawThemeFrame(g, w, h, (int) (105 * fEnv), (int) (185 * fEnv), pal);
                }

                int titleY = (int) (h * 0.26f);
                // 横贯屏幕的领域主题色炽白横斩光刃
                if (since < 28f) {
                    float lp = since / 28f;
                    int halfW = (int) (w * 0.44f * Math.min(1f, since / 4.5f));
                    int la = (int) (235 * (1f - lp * lp));
                    int cy = titleY + 23;
                    g.fill(w / 2 - halfW, cy - 1, w / 2 + halfW, cy + 2, (la << 24) | pal.primary);
                    g.fill(w / 2 - (int) (halfW * 0.72f), cy, w / 2 + (int) (halfW * 0.72f), cy + 1, (la << 24) | 0xFFF8FC);
                }

                float alpha = since < 5f ? (since / 5f) : (since > 52f ? Math.max(0f, 1f - (since - 52f) / 22f) : 1f);
                if (alpha > 0.02f) {
                    float slam = since < 7f ? (3.1f - 0.85f * (since / 7f)) : 2.25f;
                    int ta = Math.max(4, Math.min(255, (int) (alpha * 255f)));
                    var pose = g.pose();
                    pose.pushPose();
                    pose.translate(w * 0.5f, titleY, 0f);
                    pose.scale(slam, slam, 1f);
                    g.drawCenteredString(mc.font, "领  域  展  开", 1, 1, (ta << 24) | pal.dark);
                    g.drawCenteredString(mc.font, "领  域  展  开", 0, 0, (ta << 24) | 0xFFF6FA);
                    pose.popPose();

                    if (since >= 3f && nearBurst.code != DomainSealManager.CODE_GENERIC) {
                        float subAlpha = Math.min(1f, (since - 3f) / 5f) * alpha;
                        int sa = Math.max(4, Math.min(255, (int) (subAlpha * 255f)));
                        String sub = "—  " + DomainSealManager.spacedTitle(nearBurst.code) + "  —";
                        pose.pushPose();
                        pose.translate(w * 0.5f, titleY + 29f, 0f);
                        pose.scale(1.32f, 1.32f, 1f);
                        g.drawCenteredString(mc.font, sub, 1, 1, (sa << 24) | pal.dark);
                        g.drawCenteredString(mc.font, sub, 0, 0, (sa << 24) | pal.accent);
                        pose.popPose();
                    }
                }
            }
        }

        // ③ 爆发瞬间主题色高能闪屏
        if (tick < flashUntil) {
            float fp = Math.max(0f, (flashUntil - tick - partial) / Math.max(1f, flashDur));
            int fa = (int) (255 * 0.56f * fp * fp);
            if (fa > 3) g.fill(0, 0, w, h, (fa << 24) | flashRgb);
        }
    }

    /** 角色领域专属屏幕边框 + 6 层脉动暗角。 */
    private static void drawThemeFrame(GuiGraphics g, int w, int h, int vigAlpha, int borderAlpha, Palette pal) {
        int layers = 6;
        int thickX = Math.max(4, w / 28);
        int thickY = Math.max(3, h / 24);
        for (int i = 0; i < layers; i++) {
            float k = 1f - (float) i / layers;
            int a = Math.max(0, Math.min(220, (int) (vigAlpha * k * k)));
            if (a <= 1) continue;
            int c = (a << 24) | pal.dark;
            int px = i * thickX / 2;
            int py = i * thickY / 2;
            g.fill(0, py, w, py + thickY / 2 + 1, c);
            g.fill(0, h - py - thickY / 2 - 1, w, h - py, c);
            g.fill(px, 0, px + thickX / 2 + 1, h, c);
            g.fill(w - px - thickX / 2 - 1, 0, w - px, h, c);
        }
        int ba = Math.max(0, Math.min(240, borderAlpha));
        if (ba > 4) {
            int line = (ba << 24) | pal.primary;
            g.fill(0, 0, w, 3, line);
            g.fill(0, h - 3, w, h, line);
            g.fill(0, 0, 3, h, line);
            g.fill(w - 3, 0, w, h, line);
        }
    }

    private DomainIntroClient() {}
}
