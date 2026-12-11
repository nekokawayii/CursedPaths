package cn.blockforge.generated.nnnnr1201forge2;

import character.CharacterClient;
import character.toji.TojiCombat;
import character.toji.TojiFx;
import character.toji.TojiHints;
import character.toji.TojiRules;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

/**
 * 伏黑甚尔魂游 6A、段数派生与 QTE 的客户端视觉表现：
 * <ol>
 *   <li>拦截甚尔对准实体/挥空的原版呆板攻击，无缝交由魂游 6A 体系（对准方块仍完全放行挖矿）；</li>
 *   <li>准星下方 6 段平 A 节奏指示器 + 5A「天与杀意 +25%」火金增益条 + 慢刀蓄势槽；</li>
 *   <li>右侧面板智能切换「当前第 X 段 · 一键段数派生表」与「完美闪避红光 QTE 连招表」；</li>
 *   <li>世界内 3D 刀弧（冷银快斩 / 血金重劈 / 居合贯穿 / 蓄势寒芒 / 虚晃残影）与递增镜头震屏。</li>
 * </ol>
 */
public final class TojiQteVisuals {
    private record Mark(int entity, long until) {}
    private record Burst(Vec3 at, int combo, long born, int life) {}
    private record SlashArc(int owner, Vec3 at, Vec3 dir, int style, double radius, long born, int life) {}
    private record GroundCrack(Vec3 at, double radius, int seed, boolean heavy, long born, int life) {}
    private record WindupGlow(int owner, Vec3 fallbackPos, int style, int power, long born, int life) {}
    private record FeintGhost(Vec3 origin, Vec3 dir, double dist, long born, int life) {}

    private static final List<Mark> MARKS = new ArrayList<>();
    private static final List<Burst> BURSTS = new ArrayList<>();
    private static final List<SlashArc> SLASHES = new ArrayList<>();
    private static final List<GroundCrack> CRACKS = new ArrayList<>();
    private static final List<WindupGlow> WINDUPS = new ArrayList<>();
    private static final List<FeintGhost> FEINTS = new ArrayList<>();
    private static final List<Integer> PRESSED = new ArrayList<>();

    /** 战斗漫黑白闪屏（Impact Frame）毫秒级实时驱动：tier 1=轻击集中线，2=重击两段黑白反转，3=6A/满蓄三段神回黑白反转。 */
    private static long impactStartNs;
    private static int impactTier;
    private static int impactSeed;

    private static long windowUntil;
    /** 1 = 红光闪避预警，2 = 主动快慢刀节奏窗（柔和边缘不刺眼）。 */
    private static int windowMode;
    private static long chargeUntil;
    private static int chargePercent;
    private static long chainUntil;
    private static int chainStage;
    private static long normalStageUntil;
    private static int normalStage;
    private static long atkBuffUntil;
    private static int atkBuffPct;
    private static long clipSeq = 1L;

    public static boolean isChargingLocal() {
        var mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getGameTime() < chargeUntil;
    }

    public static boolean isRedQteWindow() {
        var mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getGameTime() < windowUntil && windowMode == 1;
    }

    public static int currentStageLocal() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.getGameTime() >= normalStageUntil) return 0;
        return normalStage;
    }

    /** 甚尔对准实体或挥空按左键时取消原版单调挥手攻击，避免与魂游 6A 叠伤或抢动作；对准方块完全放行。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttackInteract(InputEvent.InteractionKeyMappingTriggered e) {
        if (!e.isAttack() || !CharacterClient.toji() || ThousandMileChainClient.holding()) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || !mc.player.isAlive()) return;
        if (TojiQteClient.isAimingBlock()) return;
        e.setCanceled(true);
        e.setSwingHand(false);
    }

    public static void receive(Network.Effect e) {
        var mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        switch (e.kind()) {
            case TojiFx.QTE_ON -> {
                int life = Math.max(1, e.life());
                windowUntil = Math.max(windowUntil, now + life);
                TojiQteClient.extend(life);
                int tag = (int) e.size();
                if (tag >= 0) {
                    windowMode = 1;
                    PRESSED.clear();
                    if (mc.level != null && mc.level.getEntity(tag) != null) {
                        MARKS.add(new Mark(tag, now + life));
                    }
                    Client.shake(1);
                } else if (tag == -2) {
                    if (windowMode != 1) windowMode = 2;
                } else {
                    windowMode = 1;
                    Client.shake(1);
                }
            }
            case TojiFx.MARK -> MARKS.add(new Mark(e.owner(), now + Math.max(1, e.life())));
            case TojiFx.DODGE -> {
                if (PhotonFx.ready()) {
                    PhotonFx.spark(e.position(), 1.6, 0.8, 0xFFFF3B3B, 0xFFFF8A8A,
                        "textures/effect/glow.png", true, 6, 8, 20, 0.35);
                }
            }
            case TojiFx.COMBO -> {
                int combo = (int) e.size();
                BURSTS.add(new Burst(e.position(), combo, now, Math.max(10, e.life())));
                playEntityClip(mc, e.owner(), combo, now);
                Client.shake(combo >= 20 ? 4 : 2);
            }
            case TojiFx.POSE -> {
                int poseId = (int) e.size();
                playEntityClip(mc, e.owner(), poseId, now);
                if (poseId == TojiFx.POSE_A5 || poseId == TojiFx.POSE_B5
                    || poseId == TojiFx.POSE_A6 || poseId == TojiFx.POSE_B6) Client.shake(2);
            }
            case TojiFx.SLASH -> {
                int style = (int) e.size();
                double radius = Math.max(1.8, e.seed() / 100.0);
                Vec3 dir = e.direction().lengthSqr() > 0.001 ? e.direction().normalize() : new Vec3(0, 0, 1);
                SLASHES.add(new SlashArc(e.owner(), e.position(), dir, style, radius, now, Math.max(5, e.life())));
                boolean isLocal = mc.player != null && e.owner() == mc.player.getId();
                boolean nearPlayer = mc.player != null && e.position().distanceToSqr(mc.player.position()) <= 144.0;
                if (style == TojiFx.SLASH_SLOW_CLEAVE || style == TojiFx.SLASH_AIR_PLUNGE
                    || style == TojiFx.IMPACT_GROUND_SLAM) {
                    // 6A 终极重击 / 碎地重拳：三段漫画黑白反转闪屏 + 大范围 3D 碎地裂纹与飞溅碎岩 + 震撼震屏
                    Client.shake(radius >= 4.8 ? 8 : 6);
                    if (isLocal || nearPlayer) triggerImpactFrame(radius >= 4.5 ? 3 : 2, (int) (now ^ e.seed()));
                    CRACKS.add(new GroundCrack(findGround(mc, e.position()), Math.max(2.8, radius * 0.85),
                        (int) (now * 31 + e.seed()), true, now, 42));
                } else if (style == TojiFx.SLASH_SLOW_SWEEP || style == TojiFx.IMPACT_KICK_HEAVY
                    || style == TojiFx.IMPACT_UPPERCUT) {
                    // 4A 360° 回旋重踢 / 5A 冲天升龙拳：两段漫画黑白反转闪屏 + 3D 碎地裂纹与碎石掀飞
                    Client.shake(radius >= 4.6 ? 6 : 4);
                    if (isLocal || nearPlayer) triggerImpactFrame(2, (int) (now ^ e.seed()));
                    CRACKS.add(new GroundCrack(findGround(mc, e.position()), Math.max(2.0, radius * 0.62),
                        (int) (now * 17 + e.seed()), false, now, 30));
                } else if (style >= 20) {
                    // 1A/2A/3A 快拳/乱拳：短促高对比漫画集中线 + 拳拳到肉震感
                    Client.shake(2);
                    if (isLocal) triggerImpactFrame(1, (int) (now ^ e.seed()));
                } else {
                    Client.shake(1);
                    if (isLocal) triggerImpactFrame(1, (int) (now ^ e.seed()));
                }
            }
            case TojiFx.WINDUP -> {
                int style = (int) e.size();
                int power = (int) Math.max(0, Math.min(100, e.seed()));
                WINDUPS.add(new WindupGlow(e.owner(), e.position(), style, power, now, Math.max(3, e.life())));
                if (style == TojiFx.WINDUP_FULL_FLASH) Client.shake(2);
            }
            case TojiFx.FEINT -> {
                Vec3 dir = e.direction().lengthSqr() > 0.001 ? e.direction().normalize() : new Vec3(0, 0, 1);
                FEINTS.add(new FeintGhost(e.position(), dir, Math.max(1.0, e.size()), now, Math.max(6, e.life())));
                Client.shake(1);
            }
            case TojiFx.HUD_SYNC -> {
                int op = (int) e.size();
                if (op == TojiFx.HUD_CLEAR_PRESSED) {
                    PRESSED.clear();
                } else if (op == TojiFx.HUD_CHARGE_UPDATE) {
                    chargeUntil = now + Math.max(2, e.life());
                    chargePercent = (int) Math.max(0, Math.min(100, e.seed()));
                } else if (op == TojiFx.HUD_CHARGE_END) {
                    chargeUntil = 0;
                    chargePercent = 0;
                } else if (op == TojiFx.HUD_CHAIN_STAGE) {
                    chainUntil = now + Math.max(10, e.life());
                    chainStage = (int) e.seed();
                } else if (op == TojiFx.HUD_NORMAL_STAGE) {
                    int s = (int) e.seed();
                    if (s <= 0) { normalStage = 0; normalStageUntil = 0; }
                    else { normalStage = s; normalStageUntil = now + Math.max(5, e.life()); }
                } else if (op == TojiFx.HUD_ATK_BUFF) {
                    int pct = (int) e.seed();
                    if (pct <= 0) { atkBuffPct = 0; atkBuffUntil = 0; }
                    else { atkBuffPct = pct; atkBuffUntil = now + Math.max(5, e.life()); }
                }
            }
            default -> { }
        }
    }

    /** 统一驱动玩家或 NPC 甚尔的高张力动作，单调 token 保证连放同招也能干脆重播。 */
    private static void playEntityClip(Minecraft mc, int ownerId, int actionId, long now) {
        if (mc.level == null || actionId <= 0) return;
        Entity entity = mc.level.getEntity(ownerId);
        if (entity instanceof SorcererNpcEntity npc) {
            npc.getPersistentData().putInt("TojiVisualCombo", actionId);
            npc.getPersistentData().putLong("TojiVisualAt", now);
        } else if (entity instanceof AbstractClientPlayer player) {
            UUID uniqueToken = new UUID(ownerId, (now << 16) ^ (++clipSeq));
            MotionFallbackClient.play(player, TojiActions.clipName(actionId), uniqueToken, 0);
        }
    }

    static void noteToken(int token) {
        if (PRESSED.size() < 16) PRESSED.add(token);
    }

    static void reset() {
        windowUntil = 0;
        windowMode = 0;
        chargeUntil = 0;
        chargePercent = 0;
        chainUntil = 0;
        chainStage = 0;
        normalStageUntil = 0;
        normalStage = 0;
        atkBuffUntil = 0;
        atkBuffPct = 0;
        impactStartNs = 0;
        impactTier = 0;
        PRESSED.clear();
    }

    private static void triggerImpactFrame(int tier, int seed) {
        long nowNs = System.nanoTime();
        // 高阶闪屏不被同刻低阶闪屏覆盖
        if (impactTier > tier && (nowNs - impactStartNs) < 120_000_000L) return;
        impactStartNs = nowNs;
        impactTier = tier;
        impactSeed = seed;
    }

    /** 贴合地面高度放置 3D 碎地裂纹，防止悬空或埋进地里。 */
    private static Vec3 findGround(Minecraft mc, Vec3 at) {
        if (mc.level == null) return at;
        var pos = net.minecraft.core.BlockPos.containing(at.x, at.y + 0.5, at.z);
        for (int dy = 0; dy <= 4; dy++) {
            var check = pos.below(dy);
            if (!mc.level.getBlockState(check).isAir()) {
                return new Vec3(at.x, check.getY() + 1.03, at.z);
            }
        }
        return new Vec3(at.x, at.y - 0.85, at.z);
    }

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) {
            MARKS.clear(); BURSTS.clear(); SLASHES.clear(); CRACKS.clear(); WINDUPS.clear(); FEINTS.clear();
            reset();
            return;
        }
        long now = mc.level.getGameTime();
        if (now >= windowUntil) {
            windowMode = 0;
            if (!PRESSED.isEmpty()) PRESSED.clear();
        }
        if (now >= normalStageUntil) normalStage = 0;
        if (now >= atkBuffUntil) atkBuffPct = 0;
        MARKS.removeIf(m -> now >= m.until() || mc.level.getEntity(m.entity()) == null);
        BURSTS.removeIf(b -> now - b.born() > b.life());
        SLASHES.removeIf(s -> now - s.born() > s.life());
        CRACKS.removeIf(c -> now - c.born() > c.life());
        WINDUPS.removeIf(w -> now - w.born() > w.life());
        FEINTS.removeIf(f -> now - f.born() > f.life());
    }

    // ── HUD 绘制（由 TojiOverlay 注册）──────────────────────
    public static void drawOverlay(GuiGraphics graphics, int width, int height) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        // 0. 战斗漫黑白闪屏 & 漫画集中线（Impact Frame，毫秒级亚帧闪烁，0 着色器风险、绝对不卡黑屏）
        drawImpactFrame(graphics, width, height);
        if (!CharacterClient.toji()) return;
        long now = mc.level.getGameTime();

        // 1. 物品栏正上方安全区（彻底清空准星视野！生存避开血条/护甲/ActionBar，创造紧贴物品栏上方且位于 ActionBar 之下）
        boolean hasSurvivalBars = mc.gameMode != null && mc.gameMode.canHurtPlayer();
        int bottomY = hasSurvivalBars ? height - 74 : height - 27;
        if (now < normalStageUntil && normalStage > 0) {
            drawNormalStageBar(graphics, mc, width, bottomY - 15, now);
            bottomY -= 20;
        }
        if (now < atkBuffUntil && atkBuffPct > 0) {
            drawAtkBuffBadge(graphics, mc, width, bottomY - 13, now);
            bottomY -= 16;
        }
        if (now < chargeUntil) {
            drawChargeGauge(graphics, mc, width, bottomY - 16, now);
        } else if (now < chainUntil && chainStage > 0 && normalStage == 0) {
            drawChainBadge(graphics, mc, width, bottomY - 10);
        }

        // 2. 右侧实时派生面板：只要处于 1A~6A 段数窗内，始终优先显示「当前段数一键派生」；绝不被红光预警顶掉！
        boolean inRedQte = now < windowUntil && windowMode == 1;
        if (now < normalStageUntil && normalStage > 0) {
            drawStageBranchPanel(graphics, mc, width, height, now, inRedQte);
            if (inRedQte) drawEdgeGlow(graphics, width, height, now, 78, 0xFF2424, 18, 12);
            else if (now < windowUntil) drawEdgeGlow(graphics, width, height, now, 28, 0xD93838, 26, 18);
            return;
        }
        if (inRedQte) {
            drawEdgeGlow(graphics, width, height, now, 95, 0xFF2020, 16, 11);
            hints(graphics, width, height);
            return;
        }
        if (now < windowUntil) {
            drawEdgeGlow(graphics, width, height, now, 36, 0xD93838, 24, 16);
            hints(graphics, width, height);
        }
    }

    /**
     * 战斗漫神回「黑白反转打击帧（Impact Frame）+ 漫画集中线」纯 2D HUD 绘制：
     * <ul>
     *   <li>tier 1（1A~3A 快拳）：95ms 极速屏幕四周黑白漫画集中线（不闪全屏，清爽利落）；</li>
     *   <li>tier 2（4A/5A 重击）：145ms 经典两段反转（42ms 深墨黑底+纯白集中线 → 42ms 高光闪白+纯黑浓墨集中线 → 余韵）；</li>
     *   <li>tier 3（6A 碎地重拳 / 满蓄）：185ms 三段巅峰神回（漆黑纯白裂光 → 炽白纯黑锯齿集中线 → 暗红墨黑余震 → 消散）。</li>
     * </ul>
     */
    private static void drawImpactFrame(GuiGraphics g, int width, int height) {
        if (impactTier <= 0 || impactStartNs == 0L) return;
        double elapsedMs = (System.nanoTime() - impactStartNs) / 1_000_000.0;
        double totalMs = impactTier >= 3 ? 185.0 : (impactTier == 2 ? 145.0 : 95.0);
        if (elapsedMs < 0 || elapsedMs > totalMs) {
            impactTier = 0;
            return;
        }
        int bgArgb = 0;
        int lineRgb = 0xFFFFFF;
        int lineAlpha = 210;
        int rays = impactTier >= 3 ? 48 : (impactTier == 2 ? 36 : 22);
        boolean drawSlashCut = false;
        int cutRgb = 0xFFFFFF;

        if (impactTier == 1) {
            float fade = 1f - (float) (elapsedMs / totalMs);
            lineRgb = elapsedMs < 38.0 ? 0xFFFFFF : 0x0A0A10;
            lineAlpha = (int) (185 * fade);
        } else if (impactTier == 2) {
            if (elapsedMs < 42.0) {
                // 阶段 1：墨黑底 + 锐利纯白集中线 + 纯白斜切闪光
                bgArgb = 0xC8050509;
                lineRgb = 0xFFFFFF;
                lineAlpha = 245;
                drawSlashCut = true;
                cutRgb = 0xFFFFFF;
            } else if (elapsedMs < 84.0) {
                // 阶段 2：高光闪白 + 尖锐纯黑浓墨集中线
                bgArgb = 0xC4FFFFFF;
                lineRgb = 0x06060A;
                lineAlpha = 245;
                drawSlashCut = true;
                cutRgb = 0x06060A;
            } else {
                float fade = 1f - (float) ((elapsedMs - 84.0) / (totalMs - 84.0));
                lineRgb = 0xFFFFFF;
                lineAlpha = (int) (175 * fade);
            }
        } else {
            if (elapsedMs < 48.0) {
                // 6A 阶段 1：极高对比漆黑底 + 48 道纯白集中线 + 十字纯白撕裂光刃
                bgArgb = 0xE2030307;
                lineRgb = 0xFFFFFF;
                lineAlpha = 255;
                drawSlashCut = true;
                cutRgb = 0xFFFFFF;
            } else if (elapsedMs < 96.0) {
                // 6A 阶段 2：炽白反转帧 + 48 道纯黑浓墨集中线 + 黑色冲击十字裂刃
                bgArgb = 0xDEFFFFFF;
                lineRgb = 0x040408;
                lineAlpha = 255;
                drawSlashCut = true;
                cutRgb = 0x040408;
            } else if (elapsedMs < 132.0) {
                // 6A 阶段 3：墨黑暗红余震帧 + 炽白集中线
                bgArgb = 0x76140408;
                lineRgb = 0xFFF4E0;
                lineAlpha = 225;
            } else {
                float fade = 1f - (float) ((elapsedMs - 132.0) / (totalMs - 132.0));
                lineRgb = 0xFFFFFF;
                lineAlpha = (int) (180 * fade);
            }
        }

        if (bgArgb != 0) {
            g.fill(0, 0, width, height, bgArgb);
        }
        if (lineAlpha <= 10) return;

        float cx = width * 0.5f;
        float cy = height * 0.5f;
        float maxR = (float) Math.hypot(cx, cy) + 24f;
        float innerBase = Math.min(width, height) * (impactTier >= 3 ? 0.19f : (impactTier == 2 ? 0.23f : 0.30f));

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Matrix4f mat = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        int r = (lineRgb >>> 16) & 0xFF, gr = (lineRgb >>> 8) & 0xFF, bl = lineRgb & 0xFF;
        int outerA = Math.min(255, lineAlpha);
        int tipA = Math.max(0, lineAlpha / 6);

        for (int i = 0; i < rays; i++) {
            double h = Math.sin(i * 12.9898 + impactSeed * 78.233) * 43758.5453;
            double frac = h - Math.floor(h);
            double ang = (i / (double) rays) * Math.PI * 2.0 + (frac - 0.5) * 0.08;
            float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
            float px = -sin, py = cos;
            float inR = innerBase * (0.78f + (float) frac * 0.58f);
            float outerHalfW = (impactTier >= 3 ? 4.2f : (impactTier == 2 ? 3.2f : 2.1f)) * (0.55f + (float) frac * 1.15f);
            float tipHalfW = 0.35f;

            float ox = cx + cos * maxR, oy = cy + sin * maxR;
            float ix = cx + cos * inR, iy = cy + sin * inR;

            b.vertex(mat, ox - px * outerHalfW, oy - py * outerHalfW, 0).color(r, gr, bl, outerA).endVertex();
            b.vertex(mat, ox + px * outerHalfW, oy + py * outerHalfW, 0).color(r, gr, bl, outerA).endVertex();
            b.vertex(mat, ix + px * tipHalfW, iy + py * tipHalfW, 0).color(r, gr, bl, tipA).endVertex();
            b.vertex(mat, ix - px * tipHalfW, iy - py * tipHalfW, 0).color(r, gr, bl, tipA).endVertex();
        }

        if (drawSlashCut) {
            int cr = (cutRgb >>> 16) & 0xFF, cg = (cutRgb >>> 8) & 0xFF, cb = cutRgb & 0xFF;
            int cuts = impactTier >= 3 ? 2 : 1;
            for (int c = 0; c < cuts; c++) {
                double ang = (c == 0 ? -0.34 : 1.18) + ((impactSeed & 7) - 3.5) * 0.04;
                float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
                float px = -sin, py = cos;
                float len = maxR * 0.92f;
                float hw = impactTier >= 3 ? 5.5f : 3.6f;
                // 避开最中心 18px 保留准星识别，两端收成锐利尖锋
                for (int side : new int[]{-1, 1}) {
                    float sx = cx + cos * (18f * side), sy = cy + sin * (18f * side);
                    float ex = cx + cos * (len * side), ey = cy + sin * (len * side);
                    b.vertex(mat, sx - px * hw, sy - py * hw, 0).color(cr, cg, cb, 235).endVertex();
                    b.vertex(mat, sx + px * hw, sy + py * hw, 0).color(cr, cg, cb, 235).endVertex();
                    b.vertex(mat, ex + px * 0.5f, ey + py * 0.5f, 0).color(cr, cg, cb, 20).endVertex();
                    b.vertex(mat, ex - px * 0.5f, ey - py * 0.5f, 0).color(cr, cg, cb, 20).endVertex();
                }
            }
        }

        BufferUploader.drawWithShader(b.end());
        RenderSystem.defaultBlendFunc();
    }

    private static void drawEdgeGlow(GuiGraphics g, int width, int height, long now, int maxAlpha, int rgb, int edgeDiv, int vertDiv) {
        float pulse = 0.55f + 0.45f * (float) Math.sin(now * 0.9);
        int alpha = (int) (maxAlpha * pulse);
        int color = (alpha << 24) | rgb;
        int edge = Math.max(6, width / edgeDiv);
        int vertical = Math.max(6, height / vertDiv);
        g.fillGradient(0, 0, width, vertical, color, 0x00000000);
        g.fillGradient(0, height - vertical, width, height, 0x00000000, color);
        g.fillGradient(0, 0, edge, height, color, rgb);
        g.fillGradient(width - edge, 0, width, height, rgb, color);
    }

    /** 准星下方：6 段魂游平 A 节奏指示条（1A~6A 分段亮起 + 倍率提示）。 */
    private static void drawNormalStageBar(GuiGraphics g, Minecraft mc, int width, int y, long now) {
        int segW = 14, gap = 3;
        int totalW = TojiRules.NORMAL_STAGES * segW + (TojiRules.NORMAL_STAGES - 1) * gap;
        int startX = (width - totalW) / 2;
        for (int i = 1; i <= TojiRules.NORMAL_STAGES; i++) {
            int sx = startX + (i - 1) * (segW + gap);
            boolean lit = i <= normalStage;
            boolean current = i == normalStage;
            int col = !lit ? 0x881A1A22 : switch (i) {
                case 1, 2 -> 0xFFDCE8FF;
                case 3 -> 0xFF75F0FF;
                case 4 -> 0xFFFF8840;
                case 5 -> 0xFFFFD84D;
                default -> ((now / 2) % 2 == 0) ? 0xFFFF3838 : 0xFFFFE57A;
            };
            int h = current ? 6 : 4;
            int sy = current ? y - 1 : y;
            g.fill(sx - 1, sy - 1, sx + segW + 1, sy + h + 1, 0xCC06060A);
            g.fill(sx, sy, sx + segW, sy + h, col);
        }
        boolean blade = TojiCombat.holdingBlade(mc.player);
        String desc = blade ? switch (normalStage) {
            case 1 -> "1A 快掠斩 (0.85×)";
            case 2 -> "2A 反手切 (1.00×)";
            case 3 -> "3A 乱刃三连 (0.42×3)";
            case 4 -> "4A 沉肩重斩 (1.35×)";
            case 5 -> "5A 杀意上挑 (1.55× · 攻+25%)";
            default -> "6A 天与暴君终极绝断重击 (2.65×！)";
        } : switch (normalStage) {
            case 1 -> "1A 疾风直拳 (0.85×)";
            case 2 -> "2A 沉肩摆拳 (1.00×)";
            case 3 -> "3A 乱拳三连 (0.42×3)";
            case 4 -> "4A 回旋重踢 (1.35×)";
            case 5 -> "5A 杀意升龙拳 (1.55× · 攻+25%)";
            default -> "6A 天与暴君终极碎地重拳 (2.65×！)";
        };
        int txtCol = normalStage == 6 ? 0xFFFF5555 : (normalStage == 5 ? 0xFFFFDF7A : 0xFFE8EEF8);
        g.drawCenteredString(mc.font, desc, width / 2, y + 7, txtCol);
    }

    /** 物品栏上方：5A「天与杀意」+25% 攻击力增益进度条（带剩余时间进度，不挡准星）。 */
    private static void drawAtkBuffBadge(GuiGraphics g, Minecraft mc, int width, int y, long now) {
        long left = Math.max(0, atkBuffUntil - now);
        float ratio = Math.max(0f, Math.min(1f, left / (float) TojiRules.STAGE5_ATK_BUFF_TICKS));
        String label = String.format("⚔ 天与杀意 +%d%% (%.1fs)", atkBuffPct, left / 20.0);
        int barW = Math.max(126, mc.font.width(label) + 14);
        int x = (width - barW) / 2;
        g.fill(x, y, x + barW, y + 12, 0xCC160608);
        int fillW = (int) (barW * ratio);
        g.fill(x, y + 10, x + fillW, y + 12, 0xFFFFC845);
        g.fill(x, y, x + barW, y + 1, 0xAAFF5838);
        g.drawCenteredString(mc.font, label, width / 2, y + 1, 0xFFFFE27A);
    }

    /** 右侧实时「当前段数一键派生」面板（红光预警中仍保持可见，绝不被顶掉）。 */
    private static void drawStageBranchPanel(GuiGraphics g, Minecraft mc, int width, int height, long now, boolean inRedQte) {
        var routes = TojiHints.routesForStage(normalStage);
        if (routes.isEmpty()) return;
        var font = mc.font;
        int lineH = 11;
        int boxW = 192;
        int boxH = 30 + routes.size() * lineH;
        int x = width - boxW - 10;
        int y = (height - boxH) / 2;
        boolean buffed = now < atkBuffUntil && atkBuffPct > 0;
        int border = inRedQte ? 0xFFFF3838 : (normalStage >= 5 ? 0xFFFFD84D : 0xFFFF4545);

        g.fill(x, y, x + boxW, y + boxH, 0xD808080D);
        g.fill(x, y, x + boxW, y + 1, border);
        g.fill(x, y + boxH - 1, x + boxW, y + boxH, border);
        g.fill(x, y, x + 1, y + boxH, border);
        g.fill(x + boxW - 1, y, x + boxW, y + boxH, border);

        String title = "第 " + normalStage + " 段平A · 一键派生"
            + (inRedQte ? " [空格闪避]" : (buffed ? " [攻+25%]" : ""));
        g.drawString(font, title, x + 6, y + 4, inRedQte ? 0xFFFF7070 : (normalStage >= 5 ? 0xFFFFE078 : 0xFFFF8A8A), false);
        for (int i = 0; i < routes.size(); i++) {
            var r = routes.get(i);
            int rowY = y + 17 + i * lineH;
            g.drawString(font, "[" + r.keyLabel() + "]", x + 6, rowY, 0xFFFF5050, false);
            int nameCol = r.combo() >= 20 ? 0xFFFFE082 : 0xFFE6E6EC;
            g.drawString(font, r.name(), x + 30, rowY, nameCol, false);
        }
        String foot = normalStage < 6 ? "左键继续 " + (normalStage + 1) + "A · 蓄势中 空格/J 变招" : "左键重开 1A · 空格/J 虚晃变招";
        g.drawString(font, foot, x + 6, y + boxH - 11, 0xFFA8A2B4, false);
    }

    private static void drawChargeGauge(GuiGraphics g, Minecraft mc, int width, int y, long now) {
        int barW = 86, barH = 5;
        int x = (width - barW) / 2;
        boolean full = chargePercent >= 98;
        int border = full ? (((now / 2) % 2 == 0) ? 0xFFFFE57A : 0xFFFF3B3B) : 0xCCFF6040;
        g.fill(x - 1, y - 1, x + barW + 1, y + barH + 1, 0xD809090D);
        g.fill(x - 1, y - 1, x + barW + 1, y, border);
        g.fill(x - 1, y + barH, x + barW + 1, y + barH + 1, border);
        int fillW = (int) (barW * Math.max(0.05f, chargePercent / 100.0f));
        int fillColor = full ? 0xFFFFD84D : (chargePercent >= 50 ? 0xFFFF5533 : 0xFFE0E6F0);
        g.fill(x, y, x + fillW, y + barH, fillColor);
        g.fill(x + barW / 2, y - 1, x + barW / 2 + 1, y + barH + 1, 0xEEFFFFFF);
        boolean blade = TojiCombat.holdingBlade(mc.player);
        String label = blade
            ? (full ? "满蓄 · 松手绝断斩 / 空格·J 虚晃变招" : "慢刀蓄势 · 松手重斩 / 空格·J 虚晃变招")
            : (full ? "满蓄 · 松手碎地重拳 / 空格·J 虚晃变招" : "重拳蓄势 · 松手爆击 / 空格·J 虚晃变招");
        g.drawCenteredString(mc.font, label, width / 2, y + 8, full ? 0xFFFFE57A : 0xFFFFB090);
    }

    private static void drawChainBadge(GuiGraphics g, Minecraft mc, int width, int y) {
        String txt = switch (chainStage) {
            case 1 -> "快刀 I · 再按 R 接二连";
            case 2 -> "快刀 II · 再按 R 蓄势慢刀绝斩";
            default -> "慢刀 III · 蓄势绝斩";
        };
        g.drawCenteredString(mc.font, txt, width / 2, y, chainStage == 2 ? 0xFFFFA040 : 0xFFE6F0FF);
    }

    /** 右侧红光 QTE 连招提示面板：已按键暗灰、下一待按键亮红高亮、连招完成后自动清零。 */
    private static void hints(GuiGraphics graphics, int width, int height) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        var hints = new ArrayList<TojiHints.Hint>();
        for (var hint : TojiHints.ALL) {
            if (matches(hint.keys())) hints.add(hint);
        }
        if (hints.isEmpty()) return;
        var font = mc.font;
        int lineHeight = 10;
        int shown = Math.min(hints.size(), 13);
        int boxWidth = 176;
        int boxHeight = 30 + shown * lineHeight;
        int x = width - boxWidth - 10;
        int y = (height - boxHeight) / 2;
        graphics.fill(x, y, x + boxWidth, y + boxHeight, 0xE208080C);
        int red = windowMode == 2 ? 0xFFD94C4C : 0xFFFF3B3B;
        graphics.fill(x, y, x + boxWidth, y + 1, red);
        graphics.fill(x, y + boxHeight - 1, x + boxWidth, y + boxHeight, red);
        graphics.fill(x, y, x + 1, y + boxHeight, red);
        graphics.fill(x + boxWidth - 1, y, x + boxWidth, y + boxHeight, red);
        String header = windowMode == 2 ? "战斗节奏窗 · 派生连招" : "完美闪避 · 连招（亮红=下一键）";
        graphics.drawString(font, header, x + 5, y + 4, 0xFFFF8C8C, false);
        for (int i = 0; i < shown; i++) {
            var hint = hints.get(i);
            int rowY = y + 16 + i * lineHeight;
            int cursorX = x + 5;
            int[] keys = hint.keys();
            int nextIdx = matchedPrefixLength(keys);
            for (int k = 0; k < keys.length; k++) {
                String keyStr = TojiHints.keyName(keys[k]);
                int col = k < nextIdx ? 0xFF7A6868 : (k == nextIdx ? 0xFFFF4545 : 0xFFEEDADA);
                graphics.drawString(font, keyStr, cursorX, rowY, col, false);
                cursorX += font.width(keyStr) + 3;
            }
            int nameX = Math.max(x + 48, cursorX + 4);
            boolean isTempo = hint.combo() >= 21;
            graphics.drawString(font, hint.name(), nameX, rowY, isTempo ? 0xFFFFDF8A : 0xFFE2E2E2, false);
        }
        graphics.drawString(font, "左键6A段数派生 · 长按K慢刀 · 空格/J变招", x + 5, y + boxHeight - 11, 0xFFA8A0B0, false);
    }

    private static int matchedPrefixLength(int[] keys) {
        int index = 0;
        for (int pressed : PRESSED) {
            if (index < keys.length && pressed == keys[index]) index++;
        }
        return index;
    }

    private static boolean matches(int[] keys) {
        return matchedPrefixLength(keys) == PRESSED.size();
    }

    // ── 世界内 3D 渲染（红环 / 刀弧 / 寒芒 / 残影）────────────
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || (MARKS.isEmpty() && BURSTS.isEmpty() && SLASHES.isEmpty()
            && CRACKS.isEmpty() && WINDUPS.isEmpty() && FEINTS.isEmpty())) return;
        long now = mc.level.getGameTime();
        float pt = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();

        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);

        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean hasVerts = false;

        for (Mark mark : MARKS) {
            Entity entity = mc.level.getEntity(mark.entity());
            if (entity == null) continue;
            Vec3 center = entity.getBoundingBox().getCenter();
            double radius = Math.max(0.8, entity.getBbWidth() * 0.85);
            long left = mark.until() - now;
            double shrink = 1.0 + 0.22 * Math.sin((now + pt) * 0.6 + mark.entity());
            int alpha = (int) (200 * Math.min(1.0, Math.max(0.0, left / 6.0)));
            Client.ring(builder, ps, center, radius * shrink, 0.09, (alpha << 24) | 0xFF3B3B, cam);
            Client.ring(builder, ps, center, radius * shrink * 0.72, 0.05, (alpha << 24) | 0xFF8C8C, cam);
            if (entity instanceof LivingEntity living) {
                double top = living.getBoundingBox().maxY + 0.35 + 0.08 * Math.sin((now + pt) * 0.4);
                Client.ring(builder, ps, new Vec3(center.x, top, center.z), radius * 0.55, 0.05,
                    (alpha << 24) | 0xFF5555, cam);
            }
            hasVerts = true;
        }

        for (Burst burst : BURSTS) {
            float t = Math.max(0f, Math.min(1f, (now - burst.born() + pt) / burst.life()));
            float fade = 1f - t * t;
            int a = (int) (140 * fade);
            if (a > 8) {
                Vec3 ground = burst.at().add(0, 0.12, 0);
                double r = 0.4 + 2.4 * Math.min(1.0, t * 1.35);
                Client.ring(builder, ps, ground, r, 0.045 * fade, (a << 24) | 0xFFFF4848, cam);
                for (int i = 0; i < 6; i++) {
                    double ang = i * (Math.PI / 3.0) + burst.combo() * 0.5;
                    Vec3 radial = new Vec3(Math.cos(ang), 0.14, Math.sin(ang)).normalize();
                    Vec3 p0 = ground.add(radial.scale(0.35 + r * 0.3));
                    Vec3 p1 = ground.add(radial.scale(0.65 + r * 0.95));
                    drawPowerLine(builder, ps, p0, p1, 0.022 * fade, ((int) (185 * fade) << 24) | 0xFFFFE8D0,
                        ((int) (75 * fade) << 24) | 0xFFFF3838, cam);
                }
                hasVerts = true;
            }
        }

        for (GroundCrack crack : CRACKS) {
            float t = Math.max(0f, Math.min(1f, (now - crack.born() + pt) / crack.life()));
            drawGroundCrack(builder, ps, crack, t, cam);
            hasVerts = true;
        }

        for (SlashArc slash : SLASHES) {
            float t = Math.max(0f, Math.min(1f, (now - slash.born() + pt) / slash.life()));
            drawSlashArc(builder, ps, mc, slash, t, pt, cam);
            hasVerts = true;
        }

        for (WindupGlow w : WINDUPS) {
            float t = Math.max(0f, Math.min(1f, (now - w.born() + pt) / w.life()));
            Entity owner = mc.level.getEntity(w.owner());
            Vec3 base = owner != null ? owner.getPosition(pt).add(0, 1.05, 0) : w.fallbackPos();
            drawWindup(builder, ps, base, w, t, cam);
            hasVerts = true;
        }

        for (FeintGhost feint : FEINTS) {
            float t = Math.max(0f, Math.min(1f, (now - feint.born() + pt) / feint.life()));
            drawFeintGhost(builder, ps, feint, t, cam);
            hasVerts = true;
        }

        if (hasVerts) {
            BufferUploader.drawWithShader(builder.end());
        } else {
            builder.end().release();
        }
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        ps.popPose();
    }

    private static void drawSlashArc(BufferBuilder b, PoseStack ps, Minecraft mc, SlashArc s, float t, float pt, Vec3 cam) {
        float fade = 1f - t * t;
        int style = s.style();
        Vec3 fwd = s.dir();
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 right = fwd.cross(up);
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        else right = right.normalize();

        if (style >= 20) {
            drawMartialImpact(b, ps, mc, s, fwd, right, up, t, pt, fade, cam);
            return;
        }

        if (style == TojiFx.SLASH_IAIDO_PIERCE) {
            double halfLen = s.radius() * (0.65 + 0.35 * Math.min(1f, t * 2.5f));
            Vec3 p0 = s.at().subtract(fwd.scale(halfLen * 0.7));
            Vec3 p1 = s.at().add(fwd.scale(halfLen));
            drawPowerLine(b, ps, p0, p1, 0.06 * fade, ((int) (215 * fade) << 24) | 0xFFFFF8E8,
                ((int) (110 * fade) << 24) | 0xFFFF3030, cam);
            for (int i = -1; i <= 1; i += 2) {
                Vec3 off = right.scale(i * 0.28).add(up.scale(i * 0.12));
                drawPowerLine(b, ps, p0.add(off), p1.add(off.scale(0.4)), 0.018 * fade,
                    ((int) (155 * fade) << 24) | 0xFFFFFFFF, ((int) (40 * fade) << 24) | 0xFFFF4040, cam);
            }
            return;
        }

        if (style == TojiFx.SLASH_FAST_CROSS) {
            drawSingleArc(b, ps, s.at(), fwd, right, up, s.radius() * 0.92, 128, 32, 0.14, t, fade, 0xFF3344, 0xFFF6FAFF);
            drawSingleArc(b, ps, s.at(), fwd, right, up, s.radius() * 0.92, 128, -32, 0.14, t, fade, 0xFF3344, 0xFFF6FAFF);
            return;
        }

        if (style == TojiFx.SLASH_FAST_LEFT || style == TojiFx.SLASH_FAST_RIGHT) {
            double tilt = style == TojiFx.SLASH_FAST_LEFT ? 26 : -26;
            drawSingleArc(b, ps, s.at(), fwd, right, up, s.radius() * 0.95, 132, tilt, 0.16, t, fade, 0xFF3448, 0xFFF8FAFF);
            drawWindStream(b, ps, s.at(), fwd, right, up, s.radius() * 1.04, 148, tilt * 0.75, 0.036, t, fade, 0xFFF4FAFF);
            drawForwardSpeedLines(b, ps, s.at(), fwd, right, up, s.radius() * 0.88, 6, t, fade, 0xFFEAF4FF, 0xFFFF4555, cam);
            return;
        }

        if (style == TojiFx.SLASH_FEINT_SNAP) {
            drawSingleArc(b, ps, s.at(), fwd, right, up, s.radius() * 0.92, 125, -18, 0.16, t, fade, 0xCC48FF, 0xFFFFFFFF);
            drawWindStream(b, ps, s.at(), fwd, right, up, s.radius() * 1.05, 142, -10, 0.038, t, fade, 0xFFF4DCFF);
            drawForwardSpeedLines(b, ps, s.at(), fwd, right, up, s.radius() * 0.98, 7, t, fade, 0xFFFFFFFF, 0xFFCC44FF, cam);
            return;
        }

        if (style == TojiFx.SLASH_SLOW_SWEEP) {
            drawSingleArc(b, ps, s.at(), fwd, right, up, s.radius() * 0.96, 225, 5, 0.28, t, fade, 0xFF2818, 0xFFFFE890);
            drawWindStream(b, ps, s.at().add(0, -0.12, 0), fwd, right, up, s.radius() * 1.08, 245, 12, 0.048, t, fade, 0xFFFFE8B8);
            drawWindStream(b, ps, s.at().add(0, 0.18, 0), fwd, right, up, s.radius() * 0.88, 210, -8, 0.032, t, fade, 0xFFFF7840);
            return;
        }

        if (style == TojiFx.SLASH_AIR_PLUNGE) {
            drawSingleArc(b, ps, s.at(), fwd, right, up, s.radius() * 0.96, 158, 78, 0.28, t, fade, 0xFF2418, 0xFFFFF0A8);
            drawForwardSpeedLines(b, ps, s.at(), fwd.add(0, -0.35, 0).normalize(), right, up, s.radius() * 1.0, 8, t, fade,
                0xFFFFF2C0, 0xFFFF3820, cam);
            return;
        }

        // SLASH_SLOW_CLEAVE（默认慢刀重劈：锋利血金刃弧 + 双层高速剑风 + 8 条破空力量线）
        drawSingleArc(b, ps, s.at(), fwd, right, up, s.radius() * 0.96, 165, -45, 0.28, t, fade, 0xFF2818, 0xFFFFF0A0);
        drawWindStream(b, ps, s.at(), fwd, right, up, s.radius() * 1.08, 180, -38, 0.048, t, fade, 0xFFFFE8A8);
        drawWindStream(b, ps, s.at().add(0, 0.14, 0), fwd, right, up, s.radius() * 0.88, 155, -54, 0.032, t, fade, 0xFFFF6038);
        drawForwardSpeedLines(b, ps, s.at(), fwd, right, up, s.radius() * 1.05, 8, t, fade, 0xFFFFF5CC, 0xFFFF3020, cam);
    }

    /**
     * 3D 真实碎地表现（无视 sukunaDesblock 开关始终可见）：
     * <ol>
     *   <li>锯齿分叉纯黑墨碎地裂纹网（底层深黑裂口 + 炽白高光崩裂边缘 + 二级分支裂纹）；</li>
     *   <li>12~22 块沿真实物理抛物线炸飞、旋转翻滚并落地弹跳的 3D 立体岩石碎块！</li>
     * </ol>
     */
    private static void drawGroundCrack(BufferBuilder b, PoseStack ps, GroundCrack c, float t, Vec3 cam) {
        float expand = Math.min(1f, t * 6.5f); // 前 ~0.18s 瞬间炸开裂纹
        float fade = t < 0.65f ? 1f : Math.max(0f, 1f - (t - 0.65f) / 0.35f);
        if (fade <= 0.03f) return;

        int spokes = c.heavy() ? 14 : 8;
        int inkA = (int) (235 * fade);
        int edgeA = (int) (185 * fade * (1f - 0.35f * t));
        Vec3 g = c.at();
        Matrix4f mat = ps.last().pose();

        // 1. 中心冲击砸坑暗墨核心 + 白边（极薄贴地，不遮挡站姿）
        double pitR = (c.heavy() ? 0.75 : 0.45) * expand;
        int pitSegs = 12;
        for (int i = 0; i < pitSegs; i++) {
            double a0 = i * (Math.PI * 2.0 / pitSegs);
            double a1 = (i + 1) * (Math.PI * 2.0 / pitSegs);
            Vec3 p0 = g.add(Math.cos(a0) * pitR, 0.01, Math.sin(a0) * pitR);
            Vec3 p1 = g.add(Math.cos(a1) * pitR, 0.01, Math.sin(a1) * pitR);
            quad(b, mat, g.add(0, 0.01, 0), p0, p1, g.add(0, 0.01, 0),
                ((int) (200 * fade) << 24) | 0x050508, ((int) (130 * fade) << 24) | 0x101016);
        }

        // 2. 锯齿折线分叉漫画深墨裂痕网
        for (int i = 0; i < spokes; i++) {
            double h = Math.sin(i * 19.19 + c.seed() * 0.73) * 43758.5453;
            double frac = h - Math.floor(h);
            double baseAng = (i / (double) spokes) * Math.PI * 2.0 + (frac - 0.5) * 0.28;
            double totalLen = c.radius() * (0.68 + frac * 0.55) * expand;
            Vec3 prev = g.add(Math.cos(baseAng) * (pitR * 0.65), 0.015, Math.sin(baseAng) * (pitR * 0.65));
            int segs = 4;
            for (int s = 1; s <= segs; s++) {
                double jitter = ((s % 2 == 0 ? 1 : -1) * (0.14 + frac * 0.16));
                double segAng = baseAng + jitter;
                double dist = totalLen * (s / (double) segs);
                Vec3 next = g.add(Math.cos(segAng) * dist, 0.018, Math.sin(segAng) * dist);
                double w = (c.heavy() ? 0.11 : 0.075) * (1.0 - (s - 1) * 0.22);
                drawGroundStrip(b, mat, prev, next, w, (inkA << 24) | 0x06060A);
                if (edgeA > 15 && s <= 3) {
                    drawGroundStrip(b, mat, prev.add(0, 0.004, 0), next.add(0, 0.004, 0), w * 0.34,
                        (edgeA << 24) | 0xF4F4FF);
                }
                // 中段分叉二级细裂纹
                if (s == 2 && (i % 2 == 0 || c.heavy())) {
                    double bAng = segAng + (i % 2 == 0 ? 0.52 : -0.52);
                    Vec3 branchEnd = next.add(Math.cos(bAng) * (totalLen * 0.36), 0.0, Math.sin(bAng) * (totalLen * 0.36));
                    drawGroundStrip(b, mat, next, branchEnd, w * 0.6, ((int) (inkA * 0.85f) << 24) | 0x08080E);
                }
                prev = next;
            }
        }

        // 3. 立体 3D 抛物线炸飞翻转碎岩块（重击 22 块，中击 12 块！）
        int rocks = c.heavy() ? 22 : 12;
        double sec = t * (c.life() / 20.0);
        for (int i = 0; i < rocks; i++) {
            double h1 = Math.sin(i * 31.7 + c.seed() * 1.13) * 43758.5453;
            double f1 = h1 - Math.floor(h1);
            double h2 = Math.sin(i * 73.1 + c.seed() * 2.41) * 19381.27;
            double f2 = h2 - Math.floor(h2);
            double ang = (i / (double) rocks) * Math.PI * 2.0 + (f1 - 0.5) * 0.35;
            double vHoriz = (c.heavy() ? 2.6 : 1.7) + f1 * (c.heavy() ? 3.2 : 1.8);
            double vUp = (c.heavy() ? 4.8 : 3.2) + f2 * (c.heavy() ? 4.4 : 2.6);
            double gravity = 18.5;
            double yOff = vUp * sec - 0.5 * gravity * sec * sec;
            if (yOff < 0.0) {
                // 首次落地回弹一次
                double tHit = (2.0 * vUp) / gravity;
                double dt = Math.max(0.0, sec - tHit);
                yOff = Math.max(0.0, (vUp * 0.36) * dt - 0.5 * gravity * dt * dt);
            }
            double horiz = Math.min(c.radius() * 1.35, 0.35 + vHoriz * Math.min(sec, 0.85));
            double size = ((c.heavy() ? 0.14 : 0.10) + f2 * (c.heavy() ? 0.16 : 0.10)) * Math.min(1.0, fade * 1.4);
            if (size < 0.03) continue;
            Vec3 rockPos = g.add(Math.cos(ang) * horiz, yOff + size * 0.5, Math.sin(ang) * horiz);
            double spin = sec * (5.5 + f1 * 8.0) + i;
            drawRockCube(b, mat, rockPos, size, spin, fade);
        }
    }

    /** 贴地平面裂纹带（水平铺在地面上，不翻面、不穿帮）。 */
    private static void drawGroundStrip(BufferBuilder b, Matrix4f mat, Vec3 a, Vec3 c, double halfW, int argb) {
        Vec3 dir = c.subtract(a);
        double lenSq = dir.x * dir.x + dir.z * dir.z;
        if (lenSq < 1e-6) return;
        double inv = 1.0 / Math.sqrt(lenSq);
        Vec3 side = new Vec3(-dir.z * inv * halfW, 0, dir.x * inv * halfW);
        quad(b, mat, a.subtract(side), a.add(side), c.add(side.scale(0.55)), c.subtract(side.scale(0.55)), argb, argb);
    }

    /** 漫画高对比立体 3D 碎岩立方块（顶面亮灰白受光 + 侧面暗岩深灰，空中旋转炸飞）。 */
    private static void drawRockCube(BufferBuilder b, Matrix4f mat, Vec3 center, double r, double yaw, float fade) {
        int a = (int) (245 * fade);
        if (a <= 12) return;
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        Vec3 ax = new Vec3(cos * r, 0, sin * r);
        Vec3 az = new Vec3(-sin * r, 0, cos * r);
        Vec3 ay = new Vec3(0, r * 0.85, 0);

        Vec3 t0 = center.add(ay).subtract(ax).subtract(az);
        Vec3 t1 = center.add(ay).add(ax).subtract(az);
        Vec3 t2 = center.add(ay).add(ax).add(az);
        Vec3 t3 = center.add(ay).subtract(ax).add(az);
        Vec3 b0 = center.subtract(ay).subtract(ax).subtract(az);
        Vec3 b1 = center.subtract(ay).add(ax).subtract(az);
        Vec3 b2 = center.subtract(ay).add(ax).add(az);
        Vec3 b3 = center.subtract(ay).subtract(ax).add(az);

        int topCol = (a << 24) | 0xD4D6DC;
        int sideA = (a << 24) | 0x3C3E46;
        int sideB = (a << 24) | 0x1A1B22;
        quad(b, mat, t0, t1, t2, t3, topCol, topCol);
        quad(b, mat, b0, b1, t1, t0, sideA, sideA);
        quad(b, mat, b1, b2, t2, t1, sideB, sideB);
        quad(b, mat, b2, b3, t3, t2, sideA, sideA);
        quad(b, mat, b3, b0, t0, t3, sideB, sideB);
    }

    /**
     * 战斗漫神回纯肉体体术「白风黑边夸张拳风 / 腿风 + 紧贴拳腿螺旋飓风涡流 + 爆裂漫画力量线条」：
     * <ul>
     *   <li>实时追踪施术者拳头（右/左偏位）与踢腿高度，让夸张黑白墨边拳风真正裹在拳头与腿的周围！</li>
     *   <li>白风黑边（Ink-Edged Manga Wind）在任何明亮场景都有极强漫画对比度，同时保持准星中心通透。</li>
     * </ul>
     */
    private static void drawMartialImpact(BufferBuilder b, PoseStack ps, Minecraft mc, SlashArc s,
                                          Vec3 fwd, Vec3 right, Vec3 up, float t, float pt, float fade, Vec3 cam) {
        int style = s.style();
        double reach = Math.max(2.0, s.radius() * 0.98);
        Entity owner = mc.level != null ? mc.level.getEntity(s.owner()) : null;
        Vec3 bodyPos = owner != null ? owner.getPosition(pt) : s.at().subtract(0, 1.0, 0).subtract(fwd.scale(0.8));
        // 紧贴拳头与踢腿的锚点（右拳/左拳/腰腿高度）
        Vec3 rightFist = bodyPos.add(0, 1.12, 0).add(right.scale(0.36)).add(fwd.scale(0.55));
        Vec3 leftFist = bodyPos.add(0, 1.12, 0).subtract(right.scale(0.36)).add(fwd.scale(0.55));
        Vec3 kickCenter = bodyPos.add(0, 0.78, 0).add(fwd.scale(0.25));
        Vec3 base = bodyPos.add(0, 1.08, 0).add(fwd.scale(0.65));

        if (style == TojiFx.IMPACT_PUNCH_FAST) {
            // 1A/2A 直拳/摆拳：紧贴出拳手臂的夸张「白风黑边」螺旋拳风飓风 + 巨幅扇面拳风拖影 + 漫画速度线！
            boolean isLeft = (s.born() & 1L) == 1L;
            Vec3 fist = isLeft ? leftFist : rightFist;
            double sign = isLeft ? -1.0 : 1.0;
            drawFistVortex(b, ps, fist, fwd, right, up, reach * 1.15, 5, t, fade, 0xFFFFFFFF, 0xFF0A0A12, cam);
            drawMangaWindSwirl(b, ps, fist.add(0, -0.04, 0), fwd, right, up, reach * 0.95, 148, 16 * sign, 0.088, t, fade, 0xFFFFFFFF);
            drawMangaWindSwirl(b, ps, fist.add(0, 0.18, 0), fwd, right, up, reach * 0.78, 128, -22 * sign, 0.062, t, fade, 0xFFD8F0FF);
            drawMangaWindSwirl(b, ps, fist.add(0, -0.22, 0), fwd, right, up, reach * 1.12, 160, 6 * sign, 0.054, t, fade, 0xFFFF6878);
            drawMachCone(b, ps, fist.add(fwd.scale(0.15)), fwd, right, up, reach * 1.05, 7, t, fade, 0xFFFFFFFF, 0xFF101018, cam);
            drawForwardSpeedLines(b, ps, fist, fwd, right, up, reach * 1.38, 10, t, fade, 0xFFFFFFFF, 0xFF0E0E16, cam);
            drawImpactStar(b, ps, fist.add(fwd.scale(reach * (0.62 + 0.35 * t))), fwd, right, up, reach * 0.65, 8, t, fade,
                0xFFFFFFFF, 0xFFFF4252, cam);
            return;
        }
        if (style == TojiFx.IMPACT_PUNCH_FLURRY) {
            // 3A 乱拳三连：左右双拳交错狂卷「白风黑边」拳风飓风 + 高频交叉漫画拳风巨镰 + 12 条爆速线条
            Vec3 fist = (s.born() % 2 == 0) ? leftFist : rightFist;
            drawFistVortex(b, ps, fist, fwd, right, up, reach * 1.12, 5, t, fade, 0xFFFFFFFF, 0xFF0A0A12, cam);
            drawMangaWindSwirl(b, ps, base.add(0, 0.12, 0), fwd, right, up, reach * 0.96, 136, 32, 0.078, t, fade, 0xFFFFFFFF);
            drawMangaWindSwirl(b, ps, base.add(0, -0.14, 0), fwd, right, up, reach * 0.94, 136, -32, 0.074, t, fade, 0xFFFF5868);
            drawMangaWindSwirl(b, ps, leftFist.add(0, 0.18, 0), fwd, right, up, reach * 0.72, 112, -16, 0.052, t, fade, 0xFFD4F4FF);
            drawMangaWindSwirl(b, ps, rightFist.add(0, -0.18, 0), fwd, right, up, reach * 0.74, 112, 18, 0.052, t, fade, 0xFFFFE4A8);
            drawMachCone(b, ps, fist.add(fwd.scale(0.12)), fwd, right, up, reach * 1.05, 8, t, fade, 0xFFFFFFFF, 0xFF0E0E16, cam);
            drawForwardSpeedLines(b, ps, base, fwd, right, up, reach * 1.42, 12, t, fade, 0xFFFFFFFF, 0xFFFF3848, cam);
            drawImpactStar(b, ps, base.add(fwd.scale(reach * (0.65 + 0.35 * t))), fwd, right, up, reach * 0.68, 8, t, fade,
                0xFFFFFFFF, 0xFF0A0A12, cam);
            return;
        }
        if (style == TojiFx.IMPACT_KICK_HEAVY) {
            // 4A 360° 回旋重踢：紧贴踢腿高度狂卷 6 道夸张「白风黑边」巨幅腿风旋风 + 腿周螺旋环 + 16 条黑白切线暴甩力量线！
            drawMangaWindSwirl(b, ps, kickCenter.add(0, 0.08, 0), fwd, right, up, reach * 1.24, 285, 10, 0.105, t, fade, 0xFFFFFFFF);
            drawMangaWindSwirl(b, ps, kickCenter.add(0, -0.14, 0), fwd, right, up, reach * 1.08, 265, -8, 0.082, t, fade, 0xFFFF7838);
            drawMangaWindSwirl(b, ps, kickCenter.add(0, 0.28, 0), fwd, right, up, reach * 0.94, 240, 20, 0.068, t, fade, 0xFFFFF4DC);
            drawMangaWindSwirl(b, ps, kickCenter.add(0, -0.32, 0), fwd, right, up, reach * 1.36, 295, 2, 0.060, t, fade, 0xFFFF3C20);
            drawMangaWindSwirl(b, ps, kickCenter.add(0, 0.0, 0), fwd, right, up, reach * 0.72, 210, -18, 0.052, t, fade, 0xFFFFFFFF);
            // 踢腿外侧螺旋气旋
            drawFistVortex(b, ps, kickCenter.add(fwd.scale(0.35)), fwd, right, up, reach * 1.0, 4, t, fade, 0xFFFFF0C8, 0xFF0A0A12, cam);
            Client.ring(b, ps, bodyPos.add(0, 0.12, 0), 0.65 + reach * (0.62 + 0.72 * t), 0.065 * fade,
                ((int) (210 * fade) << 24) | 0xFF0B0B12, cam);
            Client.ring(b, ps, bodyPos.add(0, 0.14, 0), 0.62 + reach * (0.60 + 0.70 * t), 0.036 * fade,
                ((int) (235 * fade) << 24) | 0xFFFFFFFF, cam);
            for (int i = 0; i < 16; i++) {
                double ang = (i / 16.0) * Math.PI * 2.0 + t * 3.6;
                Vec3 dir = right.scale(Math.cos(ang)).add(fwd.scale(Math.sin(ang))).normalize();
                Vec3 tangent = fwd.scale(Math.cos(ang)).subtract(right.scale(Math.sin(ang))).normalize();
                double rad = reach * (0.46 + (i % 3) * 0.16 + 0.42 * t);
                Vec3 p0 = kickCenter.add(dir.scale(rad)).add(0, -0.26 + (i % 3) * 0.24, 0);
                Vec3 p1 = p0.add(tangent.scale(1.35 + 0.95 * t)).add(dir.scale(0.5 * t));
                boolean inkLine = (i % 3 == 0);
                drawPowerLine(b, ps, p0, p1, (inkLine ? 0.038 : 0.026) * fade,
                    ((int) (240 * fade) << 24) | (inkLine ? 0xFF0A0A12 : 0xFFFFFFFF),
                    ((int) (90 * fade) << 24) | (i % 2 == 0 ? 0xFFFF4820 : 0xFF0A0A12), cam);
            }
            return;
        }
        if (style == TojiFx.IMPACT_UPPERCUT) {
            // 5A 冲天升龙拳：紧贴右拳一路螺旋冲天拉起 6 层夸张「白风黑边」升龙龙卷风 + 14 条黑白金冲天速度线！
            Vec3 origin = rightFist.add(0, -0.35, 0);
            for (int i = 0; i < 6; i++) {
                double rise = -0.2 + i * 0.48 + t * 2.15;
                double rad = 0.62 + i * 0.25 + t * 0.72;
                int col = switch (i % 3) {
                    case 0 -> 0xFFFFFFFF;
                    case 1 -> 0xFFFFE478;
                    default -> 0xFFFF4C2C;
                };
                drawMangaWindSwirl(b, ps, origin.add(0, rise, 0), fwd, right, up, rad, 215 + i * 12, 28 - i * 10,
                    0.082 - i * 0.006, t, fade, col);
            }
            for (int i = 0; i < 14; i++) {
                double ang = i * (Math.PI * 2.0 / 14.0) + 0.35 + t * 1.1;
                Vec3 radial = right.scale(Math.cos(ang)).add(fwd.scale(Math.sin(ang))).normalize();
                double r0 = 0.52 + (i % 2) * 0.26 + 0.28 * t;
                Vec3 p0 = origin.add(radial.scale(r0)).add(0, -0.35 + (i % 3) * 0.26 + t * 0.55, 0);
                Vec3 p1 = p0.add(radial.scale(0.52 + 0.4 * t)).add(0, 2.05 + 1.75 * t, 0);
                boolean inkLine = (i % 3 == 0);
                drawPowerLine(b, ps, p0, p1, (inkLine ? 0.038 : 0.024) * fade,
                    ((int) (245 * fade) << 24) | (inkLine ? 0xFF080810 : 0xFFFFF8D0),
                    ((int) (80 * fade) << 24) | (i % 2 == 0 ? 0xFFFF3820 : 0xFFFFD048), cam);
            }
            drawFistVortex(b, ps, origin.add(0, 0.25, 0), up, right, fwd, reach * 1.15, 6, t, fade, 0xFFFFF4C0, 0xFF0A0A12, cam);
            return;
        }
        if (style == TojiFx.IMPACT_FEINT_ELBOW) {
            // 虚晃闪步寸劲：紧贴拳肘的紫白墨边折返拳风 + 螺旋飓风 + 10 条穿刺力量线
            drawFistVortex(b, ps, rightFist, fwd, right, up, reach * 1.05, 5, t, fade, 0xFFF8E0FF, 0xFF0A0A12, cam);
            drawMangaWindSwirl(b, ps, rightFist.add(0, 0.05, 0), fwd, right, up, reach * 0.96, 148, -18, 0.078, t, fade, 0xFFF8E0FF);
            drawMangaWindSwirl(b, ps, rightFist.add(0, -0.14, 0), fwd, right, up, reach * 0.80, 128, 20, 0.058, t, fade, 0xFFCC48FF);
            drawMachCone(b, ps, rightFist.add(fwd.scale(0.2)), fwd, right, up, reach * 1.0, 6, t, fade, 0xFFFFFFFF, 0xFF14081E, cam);
            drawForwardSpeedLines(b, ps, rightFist, fwd, right, up, reach * 1.35, 10, t, fade, 0xFFFFFFFF, 0xFFCC44FF, cam);
            return;
        }
        // IMPACT_GROUND_SLAM（6A 天与暴君 · 终极碎地重拳：拳路重压旋风 + 贴地 6 道黑白墨边巨浪 + 20 条裂地漫画力量线！）
        Vec3 ground = s.at();
        // 1) 从上往下砸地拳路的夸张螺旋冲拳风环
        drawFistVortex(b, ps, ground.add(0, 2.35, 0), up.scale(-1), right, fwd, 2.35, 5, t, fade, 0xFFFFFFFF, 0xFF080810, cam);
        // 2) 双层黑白对比贴地扩风音爆环
        Client.ring(b, ps, ground.add(0, 0.08, 0), 0.65 + s.radius() * 1.18 * t, 0.11 * fade,
            ((int) (220 * fade) << 24) | 0xFF080810, cam);
        Client.ring(b, ps, ground.add(0, 0.11, 0), 0.60 + s.radius() * 1.14 * t, 0.062 * fade,
            ((int) (245 * fade) << 24) | 0xFFFFFFFF, cam);
        Client.ring(b, ps, ground.add(0, 0.17, 0), 0.42 + s.radius() * 0.82 * t, 0.044 * fade,
            ((int) (210 * fade) << 24) | 0xFFFF3C20, cam);
        // 3) 6 道席卷四方的夸张「白风黑边」碎地拳风巨浪（外围狂卷、中心视野通透）
        for (int i = 0; i < 6; i++) {
            double r = s.radius() * (0.56 + i * 0.13);
            double tilt = (i % 2 == 0 ? 1 : -1) * (8 + i * 7);
            int col = (i % 3 == 0) ? 0xFFFFFFFF : (i % 3 == 1 ? 0xFFFFE488 : 0xFFFF4824);
            drawMangaWindSwirl(b, ps, ground.add(0, 0.16 + i * 0.16, 0), fwd, right, up, r, 255 + i * 12, tilt,
                0.095 - i * 0.008, t, fade, col);
        }
        // 4) 20 条黑白红金交错裂地力量巨线
        for (int i = 0; i < 20; i++) {
            double ang = i * (Math.PI * 2.0 / 20.0) + 0.15;
            Vec3 radial = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            double inner = 0.4 + s.radius() * 0.16 * t;
            double outer = 1.15 + s.radius() * (1.12 + (i % 3) * 0.24) * t;
            Vec3 p0 = ground.add(radial.scale(inner)).add(0, 0.07, 0);
            Vec3 p1 = ground.add(radial.scale(outer)).add(0, 0.16 + (i % 3) * 0.18, 0);
            boolean inkLine = (i % 4 == 0);
            drawPowerLine(b, ps, p0, p1, (inkLine ? 0.048 : 0.032) * fade,
                ((int) (250 * fade) << 24) | (inkLine ? 0xFF06060C : 0xFFFFF8E4),
                ((int) (105 * fade) << 24) | (i % 3 == 0 ? 0xFFFF2414 : 0xFF0A0A12), cam);
        }
        // 5) 14 条斜冲四方的碎空爆裂黑白力量线
        for (int i = 0; i < 14; i++) {
            double ang = i * (Math.PI * 2.0 / 14.0) + 0.38;
            Vec3 radial = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 p0 = ground.add(radial.scale(0.65 + (i % 2) * 0.25)).add(0, 0.18, 0);
            Vec3 p1 = ground.add(radial.scale(1.65 + (1.2 + (i % 2) * 0.5) * t)).add(0, 1.7 + (1.6 + (i % 2) * 0.45) * t, 0);
            boolean inkLine = (i % 3 == 0);
            drawPowerLine(b, ps, p0, p1, (inkLine ? 0.036 : 0.022) * fade,
                ((int) (235 * fade) << 24) | (inkLine ? 0xFF080810 : 0xFFFFFFFF),
                ((int) (80 * fade) << 24) | 0xFFFF4820, cam);
        }
        // 6) 砸地瞬间闪现超锐黑白破空十字锋芒
        if (t < 0.45f) {
            float flashF = 1f - t / 0.45f;
            double arm = (1.2 + s.radius() * 0.8) * (0.65 + 0.48 * (1f - flashF));
            Vec3 center = ground.add(0, 0.35, 0);
            drawPowerLine(b, ps, center.subtract(right.scale(arm)), center.add(right.scale(arm)), 0.072 * flashF,
                ((int) (230 * flashF) << 24) | 0xFF06060C, ((int) (175 * flashF) << 24) | 0xFF06060C, cam);
            drawPowerLine(b, ps, center.subtract(right.scale(arm * 0.96)), center.add(right.scale(arm * 0.96)), 0.038 * flashF,
                ((int) (255 * flashF) << 24) | 0xFFFFFFFF, ((int) (210 * flashF) << 24) | 0xFFFFE890, cam);
            drawPowerLine(b, ps, center.subtract(fwd.scale(arm)), center.add(fwd.scale(arm)), 0.072 * flashF,
                ((int) (230 * flashF) << 24) | 0xFF06060C, ((int) (175 * flashF) << 24) | 0xFF06060C, cam);
            drawPowerLine(b, ps, center.subtract(fwd.scale(arm * 0.96)), center.add(fwd.scale(arm * 0.96)), 0.038 * flashF,
                ((int) (255 * flashF) << 24) | 0xFFFFFFFF, ((int) (210 * flashF) << 24) | 0xFFFF4824, cam);
        }
    }

    /**
     * 紧贴拳头/手臂/踢腿轴线高速缠绕的「夸张战斗漫螺旋拳风飓风」：
     * 沿出拳轴向前拉出数圈越来越大的白风黑边螺旋气环，就像一拳挥出拳头周围卷起撕裂空气的白色漫画龙卷！
     */
    private static void drawFistVortex(BufferBuilder b, PoseStack ps, Vec3 fistOrigin, Vec3 axis, Vec3 sideA, Vec3 sideB,
                                       double length, int rings, float t, float fade,
                                       int mainRgb, int inkRgb, Vec3 cam) {
        int mainA = (int) (235 * fade);
        int inkA = (int) (205 * fade);
        if (mainA <= 10) return;
        double spinBase = t * 9.5;
        for (int r = 0; r < rings; r++) {
            double frac = (r + 0.35) / rings;
            double push = length * (frac * (0.55 + 0.65 * t));
            Vec3 center = fistOrigin.add(axis.scale(push));
            double radius = (0.22 + frac * 0.62) * (0.72 + 0.58 * t);
            double width = (0.048 + frac * 0.038) * (1.0 - 0.32 * t);
            int segs = 14;
            double startAng = spinBase + r * 1.45;
            double span = Math.PI * 1.55; // 280° 开口旋转风带，更有高速狂卷动感
            Vec3 prev = null;
            for (int i = 0; i <= segs; i++) {
                double u = i / (double) segs;
                double ang = startAng + span * u;
                double rHere = radius * (0.85 + 0.25 * u);
                Vec3 pt = center.add(sideA.scale(Math.cos(ang) * rHere))
                    .add(sideB.scale(Math.sin(ang) * rHere))
                    .add(axis.scale((u - 0.5) * 0.22));
                if (prev != null) {
                    float tip = (float) Math.sin(u * Math.PI);
                    double hw = width * (0.25 + 0.95 * tip);
                    // 先画深墨黑描边，再叠纯白锐利拳风核心
                    drawPowerLine(b, ps, prev, pt, hw * 1.55,
                        ((int) (inkA * tip) << 24) | (inkRgb & 0xFFFFFF),
                        ((int) (inkA * 0.65f * tip) << 24) | (inkRgb & 0xFFFFFF), cam);
                    drawPowerLine(b, ps, prev, pt, hw * 0.82,
                        ((int) (mainA * tip) << 24) | (mainRgb & 0xFFFFFF),
                        ((int) (mainA * 0.75f * tip) << 24) | (mainRgb & 0xFFFFFF), cam);
                }
                prev = pt;
            }
        }
    }

    /**
     * 战斗漫招牌「白风黑边（Ink-Edged）」夸张拳风/腿风巨镰弧带：
     * 底层加粗墨黑轮廓 + 上层极高对比纯白/亮色风带，两头收成针尖，极具日漫打斗视觉冲击力！
     */
    private static void drawMangaWindSwirl(BufferBuilder b, PoseStack ps, Vec3 center, Vec3 fwd, Vec3 right, Vec3 up,
                                           double radius, double spanDeg, double tiltDeg, double halfWidth,
                                           float t, float fade, int mainRgb) {
        double tilt = Math.toRadians(tiltDeg);
        Vec3 planeX = right.scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt))).normalize();
        Vec3 planeY = fwd;
        double startRad = Math.toRadians(-spanDeg * 0.5);
        double sweepRad = Math.toRadians(spanDeg) * Math.min(1.0, 0.34 + t * 2.75);
        int segs = 20;
        double outerR = radius * (0.78 + 0.48 * t);
        double inkThick = halfWidth * 2.7 * (1.0 - 0.28 * t);
        double whiteThick = halfWidth * 1.75 * (1.0 - 0.30 * t);
        Matrix4f mat = ps.last().pose();
        int inkA = (int) (215 * fade);
        int whiteA = (int) (248 * fade);
        if (whiteA <= 8) return;

        for (int i = 0; i < segs; i++) {
            double u0 = i / (double) segs;
            double u1 = (i + 1) / (double) segs;
            double ang0 = startRad + sweepRad * u0;
            double ang1 = startRad + sweepRad * u1;
            float tip0 = (float) Math.sin(u0 * Math.PI);
            float tip1 = (float) Math.sin(u1 * Math.PI);
            Vec3 dir0 = planeX.scale(Math.sin(ang0)).add(planeY.scale(Math.cos(ang0)));
            Vec3 dir1 = planeX.scale(Math.sin(ang1)).add(planeY.scale(Math.cos(ang1)));

            // 1) 底层加粗墨黑描边轮廓
            double inkOut = outerR + halfWidth * 0.32;
            double inkIn0 = Math.max(0.06, inkOut - inkThick * (0.1 + 0.9 * tip0));
            double inkIn1 = Math.max(0.06, inkOut - inkThick * (0.1 + 0.9 * tip1));
            quad(b, mat,
                center.add(dir0.scale(inkIn0)), center.add(dir0.scale(inkOut)),
                center.add(dir1.scale(inkOut)), center.add(dir1.scale(inkIn1)),
                ((int) (inkA * tip0) << 24) | 0x07070D,
                ((int) (inkA * tip1) << 24) | 0x07070D);

            // 2) 中层炽白/亮色夸张拳风主带
            double in0 = Math.max(0.06, outerR - whiteThick * (0.12 + 0.88 * tip0));
            double in1 = Math.max(0.06, outerR - whiteThick * (0.12 + 0.88 * tip1));
            quad(b, mat,
                center.add(dir0.scale(in0)), center.add(dir0.scale(outerR)),
                center.add(dir1.scale(outerR)), center.add(dir1.scale(in1)),
                ((int) (whiteA * tip0) << 24) | (mainRgb & 0xFFFFFF),
                ((int) (whiteA * tip1) << 24) | (mainRgb & 0xFFFFFF));
        }
    }

    /** 中空破音障风锥：前缘超细空心音爆环 + 呈圆锥形向后张开的高速气流棱线（绝不挡准星中心，力量感爆炸！）。 */
    private static void drawMachCone(BufferBuilder b, PoseStack ps, Vec3 origin, Vec3 dir, Vec3 sideA, Vec3 sideB,
                                     double length, int ribs, float t, float fade,
                                     int headRgb, int tailRgb, Vec3 cam) {
        int headA = (int) (230 * fade);
        int tailA = (int) (55 * fade);
        if (headA <= 10) return;
        Vec3 tip = origin.add(dir.scale(length * (0.45 + 0.75 * t)));
        double baseR = 0.42 + length * (0.34 + 0.36 * t);
        Vec3 coneBase = origin.add(dir.scale(length * (0.05 + 0.32 * t)));
        // 锥体棱线（向四周张开的高速空气撕裂线）
        for (int i = 0; i < ribs; i++) {
            double ang = (i / (double) ribs) * Math.PI * 2.0 + t * 0.75;
            Vec3 rad = sideA.scale(Math.cos(ang)).add(sideB.scale(Math.sin(ang))).normalize();
            Vec3 pTail = coneBase.add(rad.scale(baseR * (0.88 + (i % 2) * 0.22)));
            Vec3 pHead = tip.add(rad.scale(0.18 + 0.14 * t));
            drawPowerLine(b, ps, pTail, pHead, (i % 2 == 0 ? 0.026 : 0.017) * fade,
                (headA << 24) | (headRgb & 0xFFFFFF),
                (tailA << 24) | (tailRgb & 0xFFFFFF), cam);
        }
        // 中空音爆前缘细圈（极细 0.028 宽，中间完全透明）
        double ringR = 0.28 + length * (0.28 + 0.42 * t);
        Vec3 ringCenter = origin.add(dir.scale(length * (0.25 + 0.55 * t)));
        int segs = 18;
        Matrix4f mat = ps.last().pose();
        int ringArgb = ((int) (185 * fade) << 24) | (headRgb & 0xFFFFFF);
        double outer = Math.max(0.12, ringR);
        double inner = Math.max(0.06, outer - 0.032 * fade);
        for (int i = 0; i < segs; i++) {
            double a0 = i * (Math.PI * 2.0 / segs);
            double a1 = (i + 1) * (Math.PI * 2.0 / segs);
            Vec3 d0 = sideA.scale(Math.cos(a0)).add(sideB.scale(Math.sin(a0)));
            Vec3 d1 = sideA.scale(Math.cos(a1)).add(sideB.scale(Math.sin(a1)));
            quad(b, mat,
                ringCenter.add(d0.scale(inner)), ringCenter.add(d0.scale(outer)),
                ringCenter.add(d1.scale(outer)), ringCenter.add(d1.scale(inner)),
                ringArgb, ringArgb);
        }
    }

    /** 爆发点外缘放射的漫画冲击星芒力量线（中心留空不挡目标，瞬时爆裂张力极强）。 */
    private static void drawImpactStar(BufferBuilder b, PoseStack ps, Vec3 center, Vec3 fwd, Vec3 right, Vec3 up,
                                       double radius, int rays, float t, float fade,
                                       int headRgb, int tailRgb, Vec3 cam) {
        int headA = (int) (235 * fade);
        int tailA = (int) (60 * fade);
        if (headA <= 10) return;
        for (int i = 0; i < rays; i++) {
            double ang = (i / (double) rays) * Math.PI * 2.0 + 0.3;
            Vec3 radial = right.scale(Math.cos(ang)).add(up.scale(Math.sin(ang))).add(fwd.scale(0.25)).normalize();
            double r0 = 0.22 + radius * 0.28 * t;
            double r1 = r0 + radius * (0.55 + (i % 2) * 0.38) * (0.65 + 0.55 * t);
            drawPowerLine(b, ps, center.add(radial.scale(r0)), center.add(radial.scale(r1)),
                (i % 2 == 0 ? 0.026 : 0.016) * fade,
                (headA << 24) | (headRgb & 0xFFFFFF),
                (tailA << 24) | (tailRgb & 0xFFFFFF), cam);
        }
    }

    /** 沿挥击方向绘制纤细收尖、带亮白内锋的「高速拳风气流弧线」（两头尖锐收尾，层次饱满又不挡视野）。 */
    private static void drawWindStream(BufferBuilder b, PoseStack ps, Vec3 center, Vec3 fwd, Vec3 right, Vec3 up,
                                       double radius, double spanDeg, double tiltDeg, double halfWidth,
                                       float t, float fade, int rgb) {
        double tilt = Math.toRadians(tiltDeg);
        Vec3 planeX = right.scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt))).normalize();
        Vec3 planeY = fwd;
        double startRad = Math.toRadians(-spanDeg * 0.5);
        double sweepRad = Math.toRadians(spanDeg) * Math.min(1.0, 0.36 + t * 2.5);
        int segs = 18;
        double outerR = radius * (0.82 + 0.42 * t);
        double thick = halfWidth * 2.0 * (1.0 - 0.30 * t);
        double coreThick = thick * 0.38;
        Matrix4f mat = ps.last().pose();
        int maxA = (int) (205 * fade);
        int coreA = (int) (240 * fade);
        if (maxA <= 6) return;

        for (int i = 0; i < segs; i++) {
            double u0 = i / (double) segs;
            double u1 = (i + 1) / (double) segs;
            double ang0 = startRad + sweepRad * u0;
            double ang1 = startRad + sweepRad * u1;
            float tip0 = (float) Math.sin(u0 * Math.PI);
            float tip1 = (float) Math.sin(u1 * Math.PI);
            Vec3 dir0 = planeX.scale(Math.sin(ang0)).add(planeY.scale(Math.cos(ang0)));
            Vec3 dir1 = planeX.scale(Math.sin(ang1)).add(planeY.scale(Math.cos(ang1)));
            double in0 = Math.max(0.08, outerR - thick * (0.12 + 0.88 * tip0));
            double in1 = Math.max(0.08, outerR - thick * (0.12 + 0.88 * tip1));
            quad(b, mat,
                center.add(dir0.scale(in0)), center.add(dir0.scale(outerR)),
                center.add(dir1.scale(outerR)), center.add(dir1.scale(in1)),
                ((int) (maxA * tip0) << 24) | (rgb & 0xFFFFFF),
                ((int) (maxA * tip1) << 24) | (rgb & 0xFFFFFF));

            double cIn0 = Math.max(0.08, outerR - coreThick * (0.15 + 0.85 * tip0));
            double cIn1 = Math.max(0.08, outerR - coreThick * (0.15 + 0.85 * tip1));
            quad(b, mat,
                center.add(dir0.scale(cIn0)), center.add(dir0.scale(outerR)),
                center.add(dir1.scale(outerR)), center.add(dir1.scale(cIn1)),
                ((int) (coreA * tip0) << 24) | 0xFFFFFF,
                ((int) (coreA * tip1) << 24) | 0xFFFFFF);
        }
    }

    /** 沿攻击前方外缘射出数条锐利「高速力量速度线」（避开正中心准星，只走外圈轨迹，力量感与清晰度拉满）。 */
    private static void drawForwardSpeedLines(BufferBuilder b, PoseStack ps, Vec3 center, Vec3 fwd, Vec3 right, Vec3 up,
                                              double length, int count, float t, float fade,
                                              int headRgb, int tailRgb, Vec3 cam) {
        int headA = (int) (235 * fade);
        int tailA = (int) (65 * fade);
        if (headA <= 8) return;
        for (int i = 0; i < count; i++) {
            double ang = (i / (double) count) * Math.PI * 2.0 + 0.42;
            double radialOffset = 0.34 + (i % 3) * 0.16;
            Vec3 off = right.scale(Math.cos(ang) * radialOffset).add(up.scale(Math.sin(ang) * radialOffset * 0.8));
            double startPush = -0.25 + length * 0.42 * t;
            double endPush = startPush + length * (0.72 + (i % 3) * 0.24);
            Vec3 p0 = center.add(off).add(fwd.scale(startPush));
            Vec3 p1 = center.add(off.scale(0.72)).add(fwd.scale(endPush));
            drawPowerLine(b, ps, p0, p1, (0.018 + (i % 2) * 0.012) * fade,
                (headA << 24) | (headRgb & 0xFFFFFF),
                (tailA << 24) | (tailRgb & 0xFFFFFF), cam);
        }
    }

    /** 绘制单条首尾渐变、面向相机的锐利「力量线条」（a 为尾端淡色，c 为尖锋亮色）。 */
    private static void drawPowerLine(BufferBuilder b, PoseStack ps, Vec3 a, Vec3 c, double halfW,
                                      int headArgb, int tailArgb, Vec3 cam) {
        if (halfW <= 0.002) return;
        Vec3 axis = c.subtract(a);
        if (axis.lengthSqr() < 1e-6) return;
        Vec3 mid = a.add(c).scale(0.5);
        Vec3 view = cam.subtract(mid);
        Vec3 side = axis.cross(view);
        if (side.lengthSqr() < 1e-6) side = new Vec3(0, 1, 0);
        side = side.normalize();
        Vec3 sTail = side.scale(halfW * 0.45);
        Vec3 sHead = side.scale(halfW);
        quad(b, ps.last().pose(), a.subtract(sTail), a.add(sTail), c.add(sHead), c.subtract(sHead), tailArgb, headArgb);
    }

    private static void drawSingleArc(BufferBuilder b, PoseStack ps, Vec3 center, Vec3 fwd, Vec3 right, Vec3 up,
                                      double radius, double spanDeg, double tiltDeg, double width, float t, float fade,
                                      int outerRgb, int coreRgb) {
        double tilt = Math.toRadians(tiltDeg);
        Vec3 planeX = right.scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt))).normalize();
        Vec3 planeY = fwd;
        double startRad = Math.toRadians(-spanDeg * 0.5);
        double sweepRad = Math.toRadians(spanDeg) * Math.min(1.0, 0.35 + t * 2.4);
        int segs = 18;
        double outerR = radius * (0.88 + 0.24 * t);
        double innerR = Math.max(0.25, outerR - width * (1.0 - 0.38 * t));
        double coreInner = Math.max(0.25, outerR - width * 0.32);

        Matrix4f mat = ps.last().pose();
        int aOuter = (int) (160 * fade);
        int aCore = (int) (225 * fade);

        for (int i = 0; i < segs; i++) {
            double u0 = i / (double) segs;
            double u1 = (i + 1) / (double) segs;
            double ang0 = startRad + sweepRad * u0;
            double ang1 = startRad + sweepRad * u1;
            float tip0 = (float) Math.sin(u0 * Math.PI);
            float tip1 = (float) Math.sin(u1 * Math.PI);

            Vec3 dir0 = planeX.scale(Math.sin(ang0)).add(planeY.scale(Math.cos(ang0)));
            Vec3 dir1 = planeX.scale(Math.sin(ang1)).add(planeY.scale(Math.cos(ang1)));

            double wIn0 = outerR - (outerR - innerR) * (0.2 + 0.8 * tip0);
            double wIn1 = outerR - (outerR - innerR) * (0.2 + 0.8 * tip1);

            quad(b, mat,
                center.add(dir0.scale(wIn0)), center.add(dir0.scale(outerR)),
                center.add(dir1.scale(outerR)), center.add(dir1.scale(wIn1)),
                ((int) (aOuter * tip0) << 24) | (outerRgb & 0xFFFFFF),
                ((int) (aOuter * tip1) << 24) | (outerRgb & 0xFFFFFF));

            double cIn0 = outerR - (outerR - coreInner) * (0.25 + 0.75 * tip0);
            double cIn1 = outerR - (outerR - coreInner) * (0.25 + 0.75 * tip1);
            quad(b, mat,
                center.add(dir0.scale(cIn0)), center.add(dir0.scale(outerR)),
                center.add(dir1.scale(outerR)), center.add(dir1.scale(cIn1)),
                ((int) (aCore * tip0) << 24) | (coreRgb & 0xFFFFFF),
                ((int) (aCore * tip1) << 24) | (coreRgb & 0xFFFFFF));
        }
    }

    private static void drawWindup(BufferBuilder b, PoseStack ps, Vec3 center, WindupGlow w, float t, Vec3 cam) {
        boolean flash = w.style() == TojiFx.WINDUP_FULL_FLASH;
        float fade = flash ? (1f - t) : (float) Math.sin(Math.min(1f, t) * Math.PI);
        int alpha = (int) ((flash ? 195 : 145) * fade);
        if (alpha <= 8) return;

        if (flash) {
            double arm = 0.45 + 1.35 * (1f - t * 0.45f);
            double thin = 0.036 * (1f - 0.55f * t);
            drawPowerLine(b, ps, center.add(-arm, 0, 0), center.add(arm, 0, 0), thin, (alpha << 24) | 0xFFFFF5CC, (alpha << 24) | 0xFFFFD860, cam);
            drawPowerLine(b, ps, center.add(0, -arm * 0.7, 0), center.add(0, arm * 0.7, 0), thin, (alpha << 24) | 0xFFFFF5CC, (alpha << 24) | 0xFFFF5038, cam);
        } else {
            // 蓄势：5 条向身侧收束的纤细聚力力量线条（绝不画挡视线的粗红环）
            int col = w.style() == TojiFx.WINDUP_IAIDO ? 0xFFFFDF85 : 0xFFFF5038;
            double outer = 1.35 - 0.7 * t;
            double inner = Math.max(0.28, outer - 0.55);
            for (int i = 0; i < 5; i++) {
                double ang = i * (Math.PI * 2.0 / 5.0) + t * 1.4;
                Vec3 dir = new Vec3(Math.cos(ang), (i % 2 == 0 ? 0.25 : -0.2), Math.sin(ang)).normalize();
                drawPowerLine(b, ps, center.add(dir.scale(outer)), center.add(dir.scale(inner)),
                    0.018 * fade, (alpha << 24) | 0xFFFFF0CC, ((int) (alpha * 0.45f) << 24) | col, cam);
            }
        }
    }

    private static void drawFeintGhost(BufferBuilder b, PoseStack ps, FeintGhost f, float t, Vec3 cam) {
        float fade = 1f - t;
        int alpha = (int) (170 * fade);
        if (alpha <= 8) return;
        Vec3 right = f.dir().cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        else right = right.normalize();
        for (int i = -1; i <= 1; i++) {
            Vec3 offset = right.scale(i * 0.24).add(0, 0.7 + i * 0.22, 0);
            Vec3 p0 = f.origin().add(offset);
            Vec3 p1 = f.origin().add(f.dir().scale(f.dist() * (0.55 + 0.45 * t))).add(offset);
            drawPowerLine(b, ps, p0, p1, 0.022 * fade, (alpha << 24) | 0xFFFFD8EE,
                ((int) (alpha * 0.35f) << 24) | 0xFFD03860, cam);
        }
    }

    private static void quad(BufferBuilder b, Matrix4f mat, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int c0, int c1) {
        int a0 = (c0 >>> 24) & 0xFF, r0 = (c0 >>> 16) & 0xFF, g0 = (c0 >>> 8) & 0xFF, b0 = c0 & 0xFF;
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        b.vertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).color(r0, g0, b0, a0).endVertex();
        b.vertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).color(r0, g0, b0, a0).endVertex();
        b.vertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).color(r1, g1, b1, a1).endVertex();
        b.vertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).color(r1, g1, b1, a1).endVertex();
    }

    private TojiQteVisuals() {}
}
