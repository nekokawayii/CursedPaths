package character.toji;

import cn.blockforge.generated.nnnnr1201forge2.*;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 伏黑甚尔 24 条连招（保留原有 1~20，新增 21~24 快慢刀专属连招）。
 * 触发条件为「闪避/后撤/滑铲/主动快慢刀开启的战斗节奏窗内的输入序列」，
 * 由 {@link TojiQte} 收集 token、这里按长序列优先匹配，并结合 {@link TojiCombat} 时间轴调度器
 * 呈现「快刀瞬切 / 蓄势滞停慢刀 / 假动作折返 / 延时居合」的真实打击节奏。
 */
public final class TojiCombos {
    // 伤害表（保留原有 1~20，追加 21~24 快慢刀连招）
    public static final double C1 = 18, C2A = 14, C2B = 22, C3 = 20, C4 = 40, C5 = 20, C6 = 26, C7 = 30,
        C8 = 26, C9 = 24, C10 = 45, C11A = 20, C11B = 28, C11C = 35, C12 = 26, C13 = 8, C13_LAST = 30,
        C14 = 36, C15 = 32, C16 = 0, C17 = 30, C18 = 40, C19A = 24, C19B = 34, C20 = 0.8,
        C21A = 14, C21B = 16, C21C = 38, C22 = 34, C23 = 46, C24A = 24, C24B = 32;

    /** 连招配方：token 按顺序在窗口内出现过即可，中间插错键不影响。 */
    private record Recipe(int combo, int... tokens) {}

    /**
     * 五种键：**左键＝攻击 · G＝抓取/投技 · H＝咒具 · J＝身法 · K＝重击/慢刀**。
     * 同一组键在不同处境（地面/空中/背后有墙/敌人冲刺）会落到不同的招，靠顺序 + 条件自动区分。
     */
    private static final List<Recipe> RECIPES = List.of(
        // 长序列优先
        new Recipe(13, TojiQte.ATTACK, TojiQte.ATTACK, TojiQte.ATTACK, TojiQte.ATTACK,
            TojiQte.ATTACK, TojiQte.ATTACK, TojiQte.ATTACK, TojiQte.ATTACK),           // 左键连点 8 次：浮空乱打
        new Recipe(11, TojiQte.WEAPON_YUYUN, TojiQte.ATTACK, TojiQte.WEAPON_YUYUN, TojiQte.ATTACK), // 切武三连
        new Recipe(21, TojiQte.ATTACK, TojiQte.ATTACK, TojiQte.HEAVY),                 // 左→左→K：快慢三连
        new Recipe(22, TojiQte.HEAVY, TojiQte.MOBILITY, TojiQte.ATTACK),               // K→J→左：假动作折返斩
        new Recipe(19, TojiQte.ATTACK, TojiQte.MOBILITY, TojiQte.ATTACK),              // 空中体操
        new Recipe(10, TojiQte.WEAPON_YUYUN, TojiQte.WEAPON_YUYUN, TojiQte.HEAVY),     // 游云蓄力破甲
        new Recipe(15, TojiQte.MOBILITY, TojiQte.MOBILITY, TojiQte.ATTACK),            // 空中两次身法 → 蹬墙膝撞
        new Recipe(5, TojiQte.MOBILITY, TojiQte.MOBILITY, TojiQte.ATTACK),             // 地面两次身法 → 滑铲切足
        new Recipe(8, TojiQte.GRAB, TojiQte.GRAB, TojiQte.ATTACK),                     // 双 G → 夺命挡箭牌
        new Recipe(18, TojiQte.WEAPON_YUYUN, TojiQte.WEAPON_YUYUN, TojiQte.ATTACK),    // 敌人冲刺 → 打棒球
        new Recipe(7, TojiQte.WEAPON_YUYUN, TojiQte.WEAPON_YUYUN, TojiQte.ATTACK),     // 游云破膝
        new Recipe(23, TojiQte.WEAPON_YUYUN, TojiQte.HEAVY),                           // H→K：游云拖刀慢斩
        new Recipe(24, TojiQte.MOBILITY, TojiQte.HEAVY),                               // J→K：天与绝影·延时居合
        new Recipe(2, TojiQte.ATTACK, TojiQte.ATTACK),                                 // 裂骨膝撞
        new Recipe(12, TojiQte.HEAVY, TojiQte.ATTACK),                                 // 先之先·截击
        new Recipe(17, TojiQte.GRAB, TojiQte.HEAVY),                                   // 夺刃反杀
        new Recipe(3, TojiQte.MOBILITY, TojiQte.ATTACK),                               // 飞踢拉扯
        new Recipe(4, TojiQte.GRAB, TojiQte.ATTACK),                                   // 过肩重摔
        new Recipe(6, TojiQte.WEAPON_YUYUN, TojiQte.ATTACK),                           // 天逆鉾·破魔
        new Recipe(9, TojiQte.MOBILITY, TojiQte.ATTACK),                               // 空中 → 踩头处决
        new Recipe(16, TojiQte.HEAVY, TojiQte.HEAVY),                                  // 双 K 弹反
        new Recipe(14, TojiQte.ATTACK),                                                // 背后有墙 → 墙壁反杀
        new Recipe(1, TojiQte.ATTACK),                                                 // 基础闪避反击
        new Recipe(20, TojiQte.HEAVY));                                                // 完美闪避 3 次后处决

    /** 判断当前序列是否已经无更长连招前缀歧义，可用于 0 延迟秒出提升手感。 */
    public static boolean isUnambiguousTerminal(ServerPlayer p) {
        List<Integer> seq = TojiQte.sequence(p);
        if (seq.isEmpty()) return false;
        boolean matchedAny = false;
        int matchedLen = 0;
        for (Recipe recipe : RECIPES) {
            if (isSubsequence(seq, recipe.tokens()) && lastIs(seq, recipe.tokens())) {
                matchedAny = true;
                matchedLen = Math.max(matchedLen, recipe.tokens().length);
            }
        }
        if (!matchedAny) return false;
        // 检查是否存在更长的配方以当前 seq 作为前缀（等待玩家继续按键）
        for (Recipe recipe : RECIPES) {
            if (recipe.tokens().length > matchedLen && isPrefixExtension(seq, recipe.tokens())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isPrefixExtension(List<Integer> seq, int[] pattern) {
        int matched = 0;
        for (int token : seq) {
            if (matched < pattern.length && token == pattern[matched]) matched++;
        }
        return matched > 0 && matched < pattern.length;
    }

    /** 匹配并执行。返回是否命中某招。 */
    public static boolean tryMatch(ServerPlayer p) {
        if (!TojiCombat.allowed(p) || !TojiQte.inCombo(p)) return false;
        List<Integer> seq = TojiQte.sequence(p);
        if (seq.isEmpty()) return false;
        List<Recipe> hits = new java.util.ArrayList<>();
        for (Recipe recipe : RECIPES) {
            if (isSubsequence(seq, recipe.tokens()) && lastIs(seq, recipe.tokens())) hits.add(recipe);
        }
        hits.sort((a, b) -> b.tokens().length - a.tokens().length);
        for (Recipe recipe : hits) {
            if (fire(p, recipe.combo())) { TojiQte.resetSequence(p); return true; }
        }
        return false;
    }

    /** 自动输入适配（NPC 甚尔复用 1~24 全连招，窗口、条件、时间轴与特效完全共用）。 */
    public static boolean automatic(NpcBridge.NpcActor actor, int combo) {
        return combo >= 1 && combo <= 24 && TojiQte.inCombo(actor) && TojiCombat.allowed(actor)
            && !TojiCombat.isBusy(actor) && fire(actor, combo);
    }

    /**
     * 段数触发连招核心入口：根据当前魂游平 A 段数（1~6）与派生键（R / K / H / G / J）
     * 直接落到对应招式，带智能回退，不再需要死记冗长的多键组合。
     */
    public static boolean fireByStage(ServerPlayer p, int stage, int branchKind) {
        if (!TojiCombat.allowed(p) || stage < 1 || stage > TojiRules.NORMAL_STAGES) return false;
        // 附近有飞来的弹幕时，任意段数按 K 优先刀反
        if (branchKind == TojiRules.KIND_STAGE_BRANCH_K && fire(p, 16)) return true;

        int[] candidates = switch (stage) {
            case 1 -> switch (branchKind) {
                case TojiRules.KIND_STAGE_BRANCH_K -> new int[]{12, 1};
                case TojiRules.KIND_DASH_CHAIN -> new int[]{1};
                case TojiRules.KIND_STAGE_BRANCH_H -> new int[]{6, 7};
                case TojiRules.KIND_STAGE_BRANCH_G -> new int[]{4, 17};
                case TojiRules.KIND_STAGE_BRANCH_J -> new int[]{9, 3};
                default -> new int[]{};
            };
            case 2 -> switch (branchKind) {
                case TojiRules.KIND_STAGE_BRANCH_K -> new int[]{21, 12};
                case TojiRules.KIND_DASH_CHAIN -> new int[]{2, 1};
                case TojiRules.KIND_STAGE_BRANCH_H -> new int[]{7, 6};
                case TojiRules.KIND_STAGE_BRANCH_G -> new int[]{17, 4};
                case TojiRules.KIND_STAGE_BRANCH_J -> new int[]{15, 5, 3};
                default -> new int[]{};
            };
            case 3 -> switch (branchKind) {
                case TojiRules.KIND_STAGE_BRANCH_K -> new int[]{22, 21};
                case TojiRules.KIND_DASH_CHAIN -> new int[]{13, 2};
                case TojiRules.KIND_STAGE_BRANCH_H -> new int[]{18, 11, 7};
                case TojiRules.KIND_STAGE_BRANCH_G -> new int[]{8, 4};
                case TojiRules.KIND_STAGE_BRANCH_J -> new int[]{19, 24, 5};
                default -> new int[]{};
            };
            case 4 -> switch (branchKind) {
                case TojiRules.KIND_STAGE_BRANCH_K -> new int[]{23, 10};
                case TojiRules.KIND_DASH_CHAIN -> new int[]{14, 2, 1};
                case TojiRules.KIND_STAGE_BRANCH_H -> new int[]{11, 23};
                case TojiRules.KIND_STAGE_BRANCH_G -> new int[]{4, 8};
                case TojiRules.KIND_STAGE_BRANCH_J -> new int[]{24, 5, 3};
                default -> new int[]{};
            };
            case 5 -> switch (branchKind) {
                case TojiRules.KIND_STAGE_BRANCH_K -> new int[]{24, 23};
                case TojiRules.KIND_DASH_CHAIN -> new int[]{19, 13, 2};
                case TojiRules.KIND_STAGE_BRANCH_H -> new int[]{10, 11};
                case TojiRules.KIND_STAGE_BRANCH_G -> new int[]{17, 4};
                case TojiRules.KIND_STAGE_BRANCH_J -> new int[]{15, 9, 22};
                default -> new int[]{};
            };
            case 6 -> switch (branchKind) {
                case TojiRules.KIND_STAGE_BRANCH_K -> new int[]{20, 10, 23};
                case TojiRules.KIND_DASH_CHAIN -> new int[]{21, 11};
                case TojiRules.KIND_STAGE_BRANCH_H -> new int[]{23, 11};
                case TojiRules.KIND_STAGE_BRANCH_G -> new int[]{8, 17};
                case TojiRules.KIND_STAGE_BRANCH_J -> new int[]{22, 24};
                default -> new int[]{};
            };
            default -> new int[]{};
        };
        for (int combo : candidates) {
            if (fire(p, combo)) return true;
        }
        return false;
    }

    private static boolean isSubsequence(List<Integer> seq, int[] pattern) {
        int index = 0;
        for (int token : seq) {
            if (index < pattern.length && token == pattern[index]) index++;
        }
        return index == pattern.length;
    }

    private static boolean lastIs(List<Integer> seq, int[] pattern) {
        return !seq.isEmpty() && seq.get(seq.size() - 1) == pattern[pattern.length - 1];
    }

    /** 只读预览目标（不瞬移），避免条件不满足时白白瞬移玩家。 */
    private static LivingEntity peekTarget(ServerPlayer p, double reach) {
        LivingEntity t = TojiQte.target(p, reach);
        return t != null ? t : TojiQte.remembered(p);
    }

    /** 执行某一招；条件不满足返回 false 让下一招接着试。 */
    private static boolean fire(ServerPlayer p, int combo) {
        switch (combo) {
            case 1 -> { return counter(p); }
            case 2 -> { return boneKnee(p); }
            case 3 -> { return p.onGround() && flyingKick(p); }
            case 4 -> { return suplex(p); }
            case 5 -> { return p.onGround() && slideKick(p); }
            case 6 -> {
                LivingEntity peek = peekTarget(p, 5.5);
                if (peek == null || peek.getActiveEffects().stream().noneMatch(e -> e.getEffect().isBeneficial()))
                    return false;
                return breakMagic(p);
            }
            case 7 -> { return kneeStrike(p); }
            case 8 -> { return hostage(p); }
            case 9 -> { return !p.onGround() && stomp(p); }
            case 10 -> { return chargedSmash(p); }
            case 11 -> { return tripleExecute(p); }
            case 12 -> { return intercept(p); }
            case 13 -> { return flurry(p); }
            case 14 -> {
                LivingEntity peek = peekTarget(p, 5.0);
                if (peek == null || !wallBehind(p, peek)) return false;
                LivingEntity target = TojiQte.approach(p, 4.5);
                return target != null && wallBehind(p, target) && wallSlam(p, target);
            }
            case 15 -> { return !p.onGround() && parkourKick(p); }
            case 16 -> { return deflect(p); }
            case 17 -> { return disarm(p); }
            case 18 -> {
                LivingEntity peek = peekTarget(p, 5.5);
                if (peek == null || peek.getDeltaMovement().horizontalDistanceSqr() <= 0.04) return false;
                LivingEntity target = TojiQte.approach(p, 4.5);
                return target != null && bat(p, target);
            }
            case 19 -> { return !p.onGround() && aerialCombo(p); }
            case 20 -> {
                if (TojiQte.perfectCount(p) < TojiQte.PERFECT_PER_EXECUTE) return false;
                return execute(p);
            }
            case 21 -> { return tempoTriSlash(p); }
            case 22 -> { return feintBackstab(p); }
            case 23 -> { return dragSweepSlow(p); }
            case 24 -> { return iaidoDelayedCut(p); }
            default -> { return false; }
        }
    }

    // ── 21~24 新增快慢刀专属连招 ─────────────────────────

    /** 21. 疾风骤雨 · 快慢三连（左→左→K）：第 1 刻快刀 → 第 4 刻快刀 → 骤停蓄势 8 刻 → 第 12 刻血金重劈。 */
    private static boolean tempoTriSlash(ServerPlayer p) {
        LivingEntity first = TojiQte.approach(p, 4.8);
        if (first == null) return false;
        int targetId = first.getId();
        fx(p, 21, first.position());
        p.swing(InteractionHand.MAIN_HAND, true);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
            SoundSource.PLAYERS, 0.95f, 1.75f);
        say(p, "疾风骤雨 · 快慢三连！");

        TojiCombat.schedule(p, 18, 11,
            new TojiCombat.Step(1, actor -> {
                LivingEntity t = resolveTarget(actor, targetId, 5.5);
                if (t == null) return;
                Vec3 dir = dirTo(actor, t);
                TojiCombat.broadcastSlash(actor, t.position().add(0, 1.0, 0), dir, TojiFx.SLASH_FAST_RIGHT, 6, 3.2);
                hit(actor, t, C21A, 0.15, 0, 6);
            }),
            new TojiCombat.Step(4, actor -> {
                LivingEntity t = resolveTarget(actor, targetId, 5.5);
                if (t == null) return;
                Vec3 dir = dirTo(actor, t);
                actor.swing(InteractionHand.MAIN_HAND, true);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.PLAYERS, 0.95f, 1.95f);
                TojiCombat.broadcastSlash(actor, t.position().add(0, 1.15, 0), dir, TojiFx.SLASH_FAST_LEFT, 6, 3.3);
                hit(actor, t, C21B, 0.2, 0, 8);
                // 立刻转入骤停蓄势（拉高节奏反差！）
                TojiCombat.broadcastWindup(actor, actor.position().add(0, 1.05, 0), dir,
                    TojiFx.WINDUP_SLOW, 8, 80);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
                    SoundSource.PLAYERS, 0.5f, 0.55f);
            }),
            new TojiCombat.Step(10, actor -> {
                TojiCombat.broadcastWindup(actor, actor.position().add(0, 1.1, 0), actor.getLookAngle(),
                    TojiFx.WINDUP_FULL_FLASH, 4, 100);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.TRIDENT_RETURN,
                    SoundSource.PLAYERS, 0.85f, 1.7f);
            }),
            new TojiCombat.Step(12, actor -> {
                LivingEntity t = resolveTarget(actor, targetId, 6.5);
                if (t == null) return;
                Vec3 dir = dirTo(actor, t);
                Vec3 dest = TojiCombat.stepDash(actor, dir, 1.8);
                actor.teleportTo(dest.x, dest.y, dest.z);
                actor.swing(InteractionHand.MAIN_HAND, true);
                TojiCombat.broadcastSlash(actor, t.position().add(0, 1.1, 0), dir, TojiFx.SLASH_SLOW_CLEAVE, 15, 4.4);
                hit(actor, t, C21C, 1.35, 0.35, 22);
                TojiQte.dust(actor.serverLevel(), t.position(), 2.8);
                actor.serverLevel().playSound(null, t.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                    SoundSource.PLAYERS, 1.15f, 0.58f);
            }));
        return true;
    }

    /** 22. 虚实相生 · 假动作折返斩（K→J→左）：5 刻重劈假动作 → 留残影滑至背后死角 → 第 7 刻极速破甲背刺。 */
    private static boolean feintBackstab(ServerPlayer p) {
        LivingEntity first = TojiQte.approach(p, 5.5);
        if (first == null) return false;
        int targetId = first.getId();
        fx(p, 22, first.position());
        TojiCombat.broadcastWindup(p, p.position().add(0, 1.05, 0), dirTo(p, first), TojiFx.WINDUP_SLOW, 5, 70);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
            SoundSource.PLAYERS, 0.55f, 0.58f);
        say(p, "虚实相生 · 假动作折返！");

        TojiCombat.schedule(p, 13, 0,
            new TojiCombat.Step(5, actor -> {
                LivingEntity t = resolveTarget(actor, targetId, 8.0);
                if (t == null) return;
                Vec3 origin = actor.position();
                Vec3 away = t.getLookAngle().multiply(1, 0, 1);
                if (away.lengthSqr() < 0.01) away = dirTo(actor, t);
                Vec3 behindTarget = t.position().subtract(away.normalize().scale(1.5));
                Vec3 moveVec = behindTarget.subtract(origin).multiply(1, 0, 1);
                Vec3 dir = moveVec.lengthSqr() > 0.01 ? moveVec.normalize() : dirTo(actor, t);
                Vec3 dest = TojiCombat.stepDash(actor, dir, Math.min(6.0, moveVec.length()));
                TojiCombat.broadcastFeint(actor, origin, dir, origin.distanceTo(dest), 14);
                actor.teleportTo(dest.x, dest.y, dest.z);
                actor.hurtMarked = true;
                Curse.data(actor).putLong(TojiQte.K_IFRAME, TojiQte.now(actor) + 10);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.PLAYERS, 0.6f, 1.85f);
            }),
            new TojiCombat.Step(7, actor -> {
                LivingEntity t = resolveTarget(actor, targetId, 5.0);
                if (t == null) return;
                Vec3 dir = dirTo(actor, t);
                actor.swing(InteractionHand.MAIN_HAND, true);
                TojiCombat.broadcastSlash(actor, t.position().add(0, 1.05, 0), dir, TojiFx.SLASH_FEINT_SNAP, 9, 3.8);
                hit(actor, t, C22, 0.9, 0.40, 24);
                actor.serverLevel().playSound(null, t.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.PLAYERS, 1.05f, 1.95f);
                actor.serverLevel().playSound(null, t.blockPosition(), SoundEvents.TRIDENT_HIT,
                    SoundSource.PLAYERS, 0.85f, 1.4f);
            }));
        return true;
    }

    /** 23. 游云 · 蓄势裂地拖刀斩（H→K）：沉肩拖刀蓄势 9 刻（可虚晃取消）→ 突进 270° 血金狂暴横扫。 */
    private static boolean dragSweepSlow(ServerPlayer p) {
        LivingEntity peek = peekTarget(p, 6.5);
        if (peek == null) return false;
        int targetId = peek.getId();
        fx(p, 23, peek.position());
        TojiCombat.broadcastWindup(p, p.position().add(0, 0.6, 0), dirTo(p, peek), TojiFx.WINDUP_DRAG, 9, 85);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.GRINDSTONE_USE,
            SoundSource.PLAYERS, 0.7f, 0.7f);
        say(p, "游云 · 拖刀蓄势…（空格/J 可变招）");

        TojiCombat.schedule(p, 17, 9,
            new TojiCombat.Step(7, actor -> {
                TojiCombat.broadcastWindup(actor, actor.position().add(0, 0.9, 0), actor.getLookAngle(),
                    TojiFx.WINDUP_FULL_FLASH, 4, 100);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.TRIDENT_RETURN,
                    SoundSource.PLAYERS, 0.9f, 1.55f);
            }),
            new TojiCombat.Step(9, actor -> {
                LivingEntity t = resolveTarget(actor, targetId, 9.0);
                Vec3 dir = t != null ? dirTo(actor, t) : actor.getLookAngle().multiply(1, 0, 1).normalize();
                if (dir.lengthSqr() < 0.01) dir = new Vec3(0, 0, 1);
                Vec3 dest = TojiCombat.stepDash(actor, dir, 4.2);
                actor.teleportTo(dest.x, dest.y, dest.z);
                actor.hurtMarked = true;
                actor.swing(InteractionHand.MAIN_HAND, true);
                TojiCombat.broadcastSlash(actor, actor.position().add(0, 1.0, 0).add(dir.scale(1.0)), dir,
                    TojiFx.SLASH_SLOW_SWEEP, 16, 4.8);
                int hits = 0;
                for (LivingEntity near : actor.serverLevel().getEntitiesOfClass(LivingEntity.class,
                        new AABB(actor.position(), actor.position()).inflate(4.8),
                        e -> e != actor && e.isAlive() && CombatSettings.canHit(actor, e))) {
                    boolean main = (t != null && near == t) || hits == 0;
                    hit(actor, near, main ? C23 : C23 * 0.65, main ? 1.5 : 1.1, main ? 0.35 : 0.2, main ? 24 : 14);
                    hits++;
                }
                TojiQte.dust(actor.serverLevel(), actor.position().add(dir.scale(1.5)), 3.6);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                    SoundSource.PLAYERS, 1.2f, 0.5f);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.ANVIL_LAND,
                    SoundSource.PLAYERS, 0.45f, 0.55f);
                say(actor, "游云 · 裂地拖刀斩！");
            }));
        return true;
    }

    /** 24. 天与绝影 · 延时居合斩（J→K）：伏身静滞 10 刻（可取消）→ 贯穿瞬闪过身 → 4 刻后延迟裂斩二次爆发！ */
    private static boolean iaidoDelayedCut(ServerPlayer p) {
        LivingEntity peek = peekTarget(p, 8.0);
        if (peek == null) return false;
        int targetId = peek.getId();
        fx(p, 24, peek.position());
        TojiCombat.broadcastWindup(p, p.position().add(0, 0.85, 0), dirTo(p, peek), TojiFx.WINDUP_IAIDO, 10, 95);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
            SoundSource.PLAYERS, 0.9f, 0.55f);
        say(p, "天与绝影 · 居合蓄势…");

        TojiCombat.schedule(p, 20, 10,
            new TojiCombat.Step(8, actor -> {
                TojiCombat.broadcastWindup(actor, actor.position().add(0, 1.0, 0), actor.getLookAngle(),
                    TojiFx.WINDUP_FULL_FLASH, 4, 100);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.TRIDENT_RETURN,
                    SoundSource.PLAYERS, 0.95f, 1.9f);
            }),
            new TojiCombat.Step(10, actor -> {
                LivingEntity t = resolveTarget(actor, targetId, 10.0);
                Vec3 origin = actor.position();
                Vec3 dir = t != null ? dirTo(actor, t) : actor.getLookAngle().multiply(1, 0, 1).normalize();
                if (dir.lengthSqr() < 0.01) dir = new Vec3(0, 0, 1);
                double dist = t != null ? Math.min(8.0, origin.distanceTo(t.position()) + 3.2) : 6.0;
                Vec3 dest = TojiCombat.stepDash(actor, dir, dist);
                TojiCombat.broadcastFeint(actor, origin, dir, origin.distanceTo(dest), 14);
                TojiCombat.broadcastSlash(actor, origin.lerp(dest, 0.5).add(0, 1.05, 0), dir,
                    TojiFx.SLASH_IAIDO_PIERCE, 16, Math.max(4.0, origin.distanceTo(dest)));
                actor.teleportTo(dest.x, dest.y, dest.z);
                actor.hurtMarked = true;
                Curse.data(actor).putLong(TojiQte.K_IFRAME, TojiQte.now(actor) + 10);
                actor.swing(InteractionHand.MAIN_HAND, true);
                if (t != null) hit(actor, t, C24A, 0.15, 0.25, 16);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.PLAYERS, 0.7f, 1.65f);
                actor.serverLevel().playSound(null, actor.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.PLAYERS, 1.15f, 1.6f);
            }),
            new TojiCombat.Step(14, actor -> {
                LivingEntity t = resolveTarget(actor, targetId, 14.0);
                if (t == null) return;
                Vec3 dir = dirTo(actor, t);
                TojiCombat.broadcastSlash(actor, t.position().add(0, 1.1, 0), dir, TojiFx.SLASH_FAST_CROSS, 12, 4.0);
                hit(actor, t, C24B, 1.1, 0.45, 24);
                TojiQte.dust(actor.serverLevel(), t.position(), 2.8);
                actor.serverLevel().playSound(null, t.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                    SoundSource.PLAYERS, 1.2f, 0.62f);
                say(actor, "天与绝影 · 延时裂斩！");
            }));
        return true;
    }

    // ── 1~5 入门 ─────────────────────────────────────────
    private static boolean counter(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.5);
        if (target == null) { miss(p, 1); return false; }
        hit(p, target, C1, 1.2, 0, 0);
        TojiCombat.broadcastSlash(p, target.position().add(0, 1.0, 0), dirTo(p, target), TojiFx.SLASH_FAST_RIGHT, 8, 3.2);
        fx(p, 1, target.position());
        say(p, "闪避反击");
        return true;
    }

    private static boolean boneKnee(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.0);
        if (target == null) return false;
        int id = target.getId();
        hit(p, target, C2A, 0.25, 0, 6);
        fx(p, 2, target.position());
        say(p, "裂骨膝撞 · 破甲 20%");
        TojiCombat.schedule(p, 6, 0, new TojiCombat.Step(3, actor -> {
            LivingEntity t = resolveTarget(actor, id, 5.0);
            if (t == null) return;
            TojiCombat.broadcastSlash(actor, t.position().add(0, 1.0, 0), dirTo(actor, t), TojiFx.SLASH_FAST_LEFT, 8, 3.0);
            hit(actor, t, C2B, 0.8, 0.2, 10);
        }));
        return true;
    }

    private static boolean flyingKick(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.5);
        if (target == null) return false;
        hit(p, target, C3, 2.4, 0, 10);
        TojiQte.stun(p, target, 10);
        fx(p, 3, target.position());
        say(p, "飞踢拉扯 · 打断");
        return true;
    }

    private static boolean suplex(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 2.8);
        if (target == null) return false;
        if (target.getBbWidth() > p.getBbWidth() + 0.35) {
            p.displayClientMessage(Component.literal("体型太大，摔不动").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        hit(p, target, C4, 0.2, 0, 40);
        TojiQte.stun(p, target, 40);
        target.setDeltaMovement(0, -0.6, 0);
        TojiQte.dust(p.serverLevel(), target.position(), 2.2);
        fx(p, 4, target.position());
        say(p, "过肩重摔 · 眩晕 2 秒");
        return true;
    }

    private static boolean slideKick(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 3.8);
        if (target == null) return false;
        hit(p, target, C5, 0.4, 0, 30);
        TojiQte.stun(p, target, 30);
        fx(p, 5, target.position());
        say(p, "滑铲切足 · 硬直 1.5 秒");
        return true;
    }

    // ── 6~10 进阶 ────────────────────────────────────────
    private static boolean breakMagic(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.5);
        if (target == null) return false;
        target.getActiveEffects().stream().filter(effect -> effect.getEffect().isBeneficial()).toList()
            .forEach(effect -> target.removeEffect(effect.getEffect()));
        hit(p, target, C6, 0.6, 0.5, 10);
        TojiCombat.broadcastSlash(p, target.position().add(0, 1.0, 0), dirTo(p, target), TojiFx.SLASH_FAST_CROSS, 10, 3.6);
        fx(p, 6, target.position());
        say(p, "天逆鉾·破魔");
        return true;
    }

    private static boolean kneeStrike(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.5);
        if (target == null) return false;
        hit(p, target, C7, 0.7, 0, 8);
        if (!TojiQte.tenkaBroken(p)) target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2));
        TojiCombat.broadcastSlash(p, target.position().add(0, 0.6, 0), dirTo(p, target), TojiFx.SLASH_FAST_LEFT, 9, 3.4);
        fx(p, 7, target.position());
        say(p, "游云·破膝击");
        return true;
    }

    private static boolean hostage(ServerPlayer p) {
        LivingEntity shield = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity living : p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                new AABB(p.position(), p.position()).inflate(3.0),
                t -> t != p && t.isAlive() && CombatSettings.canHit(p, t))) {
            double d = living.distanceToSqr(p);
            if (d < best) { best = d; shield = living; }
        }
        CompoundTagHolder.hold(p, shield);
        Curse.data(p).putLong(TojiQte.K_IFRAME, TojiQte.now(p) + 20);
        Curse.data(p).putLong(TojiQte.K_NEXT, TojiQte.now(p) + 40);
        Curse.data(p).putDouble(TojiQte.K_MULT, 2.0);
        LivingEntity target = TojiQte.approach(p, 4.0);
        if (target != null) hit(p, target, C8, 1.0, 0, 8);
        fx(p, 8, p.position());
        say(p, shield != null ? "夺命挡箭牌 · 替死鬼就位" : "夺命挡箭牌（附近没有可抓的东西）");
        return true;
    }

    private static boolean stomp(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.0);
        if (target == null) return false;
        hit(p, target, C9, 0.6, 0, 40);
        target.setDeltaMovement(0, -0.4, 0);
        p.fallDistance = 0;
        Curse.data(p).putBoolean("TojiAirDodged", false);
        fx(p, 9, target.position());
        say(p, "踩头处决 · 击倒");
        return true;
    }

    /** 10. 游云蓄力破甲：升级为 7 刻延迟慢刀蓄势（可取消变招）→ 过顶爆发重砸。 */
    private static boolean chargedSmash(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.8);
        if (target == null) return false;
        int id = target.getId();
        fx(p, 10, target.position());
        TojiCombat.broadcastWindup(p, p.position().add(0, 1.15, 0), dirTo(p, target), TojiFx.WINDUP_SLOW, 7, 90);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
            SoundSource.PLAYERS, 0.55f, 0.55f);
        say(p, "蓄力破甲 · 蓄势重砸…");

        TojiCombat.schedule(p, 14, 7, new TojiCombat.Step(7, actor -> {
            LivingEntity t = resolveTarget(actor, id, 6.5);
            if (t == null) return;
            Vec3 dir = dirTo(actor, t);
            TojiCombat.broadcastSlash(actor, t.position().add(0, 1.0, 0), dir, TojiFx.SLASH_SLOW_CLEAVE, 15, 4.2);
            hit(actor, t, C10, 1.4, 0.5, 20);
            for (LivingEntity near : actor.serverLevel().getEntitiesOfClass(LivingEntity.class,
                    new AABB(t.position(), t.position()).inflate(2.5),
                    e -> e != actor && e != t && e.isAlive() && CombatSettings.canHit(actor, e))) {
                hit(actor, near, C10 * 0.5, 1.0, 0, 10);
            }
            TojiQte.dust(actor.serverLevel(), t.position(), 3.2);
            actor.serverLevel().playSound(null, t.blockPosition(), SoundEvents.ANVIL_LAND,
                SoundSource.PLAYERS, 0.45f, 0.58f);
            say(actor, "蓄力破甲 · 无视 50% 护甲");
        }));
        return true;
    }

    // ── 11~15 精通 ────────────────────────────────────────
    /** 11. 极速切武·三连处决：升级为第 1 / 5 / 11 刻「快→快→重慢刀」三段错落处决！ */
    private static boolean tripleExecute(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.5);
        if (target == null) return false;
        int id = target.getId();
        Curse.data(p).putLong(TojiQte.K_IFRAME, TojiQte.now(p) + 30);
        fx(p, 11, target.position());
        say(p, "极速切武 · 三连处决！");

        TojiCombat.schedule(p, 15, 10,
            new TojiCombat.Step(1, actor -> {
                LivingEntity t = resolveTarget(actor, id, 5.5);
                if (t == null) return;
                TojiCombat.broadcastSlash(actor, t.position().add(0, 1.0, 0), dirTo(actor, t), TojiFx.SLASH_FAST_LEFT, 6, 3.2);
                hit(actor, t, C11A, 0.15, 0.4, 10);
            }),
            new TojiCombat.Step(5, actor -> {
                LivingEntity t = resolveTarget(actor, id, 5.5);
                if (t == null) return;
                TojiCombat.broadcastSlash(actor, t.position().add(0, 1.15, 0), dirTo(actor, t), TojiFx.SLASH_FAST_RIGHT, 6, 3.4);
                hit(actor, t, C11B, 0.3, 0, 14);
                TojiCombat.broadcastWindup(actor, actor.position().add(0, 1.1, 0), dirTo(actor, t), TojiFx.WINDUP_FULL_FLASH, 6, 95);
            }),
            new TojiCombat.Step(11, actor -> {
                LivingEntity t = resolveTarget(actor, id, 6.5);
                if (t == null) return;
                TojiCombat.broadcastSlash(actor, t.position().add(0, 1.1, 0), dirTo(actor, t), TojiFx.SLASH_SLOW_CLEAVE, 15, 4.4);
                hit(actor, t, C11C, 1.8, 0.35, 20);
                actor.serverLevel().playSound(null, t.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                    SoundSource.PLAYERS, 1.15f, 0.6f);
            }));
        return true;
    }

    private static boolean intercept(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 12.0);
        if (target == null) return false;
        hit(p, target, C12, 1.2, 0, 20);
        TojiQte.stun(p, target, 20);
        TojiCombat.broadcastSlash(p, target.position().add(0, 1.0, 0), dirTo(p, target), TojiFx.SLASH_FAST_RIGHT, 9, 3.6);
        fx(p, 12, target.position());
        say(p, "先之先·截击");
        return true;
    }

    /** 13. 游云·浮空乱打：升级为 6 段极速快打（每 2 刻一击）+ 延迟 4 刻终结重挑浮空！ */
    private static boolean flurry(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.0);
        if (target == null) return false;
        int id = target.getId();
        fx(p, 13, target.position());
        say(p, "游云 · 浮空乱打！");

        TojiCombat.Step[] steps = new TojiCombat.Step[7];
        for (int i = 0; i < 6; i++) {
            final int idx = i;
            steps[i] = new TojiCombat.Step(1 + i * 2, actor -> {
                LivingEntity t = resolveTarget(actor, id, 5.2);
                if (t == null) return;
                int style = (idx % 2 == 0) ? TojiFx.SLASH_FAST_LEFT : TojiFx.SLASH_FAST_RIGHT;
                TojiCombat.broadcastSlash(actor, t.position().add(0, 0.9 + (idx % 3) * 0.15, 0),
                    dirTo(actor, t), style, 5, 2.8);
                hit(actor, t, C13 * 1.33, 0, 0, 4);
            });
        }
        steps[6] = new TojiCombat.Step(16, actor -> {
            LivingEntity t = resolveTarget(actor, id, 5.8);
            if (t == null) return;
            TojiCombat.broadcastSlash(actor, t.position().add(0, 1.2, 0), dirTo(actor, t), TojiFx.SLASH_SLOW_CLEAVE, 12, 3.8);
            hit(actor, t, C13_LAST, 0, 0, 14);
            var v = t.getDeltaMovement();
            t.setDeltaMovement(v.x * 0.3, 0.55, v.z * 0.3);
            t.hurtMarked = true;
            actor.serverLevel().playSound(null, t.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                SoundSource.PLAYERS, 1.05f, 0.7f);
        });
        TojiCombat.schedule(p, 18, 0, steps);
        return true;
    }

    private static boolean wallSlam(ServerPlayer p, LivingEntity target) {
        hit(p, target, C14, 1.0, 1.0, 40);
        TojiQte.stun(p, target, 40);
        TojiQte.dust(p.serverLevel(), target.position(), 2.0);
        fx(p, 14, target.position());
        say(p, "墙壁反杀 · 脑震荡");
        return true;
    }

    private static boolean parkourKick(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 10.0);
        if (target == null) return false;
        Vec3 behind = target.position().subtract(target.getLookAngle().multiply(1.2, 0, 1.2));
        p.teleportTo(behind.x, p.position().y, behind.z);
        p.hurtMarked = true;
        hit(p, target, C15, 2.6, 0, 20);
        fx(p, 15, target.position());
        say(p, "跑酷踩头 · 蹬墙处决");
        return true;
    }

    // ── 16~20 大师 ────────────────────────────────────────
    private static boolean deflect(ServerPlayer p) {
        Projectile nearest = null;
        double best = Double.MAX_VALUE;
        for (Projectile projectile : p.serverLevel().getEntitiesOfClass(Projectile.class,
                new AABB(p.position(), p.position()).inflate(5.0), t -> t.isAlive() && t.getOwner() != p)) {
            double d = projectile.distanceToSqr(p);
            if (d < best) { best = d; nearest = projectile; }
        }
        if (nearest == null) return false;
        Vec3 back = nearest.getDeltaMovement().scale(-2.0);
        nearest.setDeltaMovement(back);
        nearest.hurtMarked = true;
        ServerLevel level = p.serverLevel();
        level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1f, 1.8f);
        TojiCombat.broadcastSlash(p, p.getEyePosition(), p.getLookAngle(), TojiFx.SLASH_FAST_CROSS, 9, 3.0);
        fx(p, 16, p.getEyePosition());
        say(p, "刀反 · 弹道翻倍返还");
        return true;
    }

    private static boolean disarm(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 3.2);
        if (target == null) return false;
        var hand = target.getMainHandItem();
        if (!hand.isEmpty()) {
            target.spawnAtLocation(hand.copy());
            target.setItemInHand(InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        }
        hit(p, target, C17, 1.4, 0, 16);
        TojiCombat.broadcastSlash(p, target.position().add(0, 1.0, 0), dirTo(p, target), TojiFx.SLASH_FEINT_SNAP, 10, 3.2);
        fx(p, 17, target.position());
        say(p, "夺刃反杀");
        return true;
    }

    private static boolean bat(ServerPlayer p, LivingEntity target) {
        if (target == null) return false;
        hit(p, target, C18, 0, 0, 16);
        Vec3 back = target.getDeltaMovement().scale(-1.6);
        target.setDeltaMovement(back.x, Math.max(0.3, back.y), back.z);
        target.hurtMarked = true;
        TojiCombat.broadcastSlash(p, target.position().add(0, 1.0, 0), dirTo(p, target), TojiFx.SLASH_SLOW_SWEEP, 13, 4.2);
        fx(p, 18, target.position());
        say(p, "游云·打棒球");
        return true;
    }

    private static boolean aerialCombo(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 4.5);
        if (target == null) return false;
        int id = target.getId();
        hit(p, target, C19A, 0.35, 0, 6);
        fx(p, 19, target.position());
        say(p, "空中体操 · 击坠");
        TojiCombat.schedule(p, 8, 0, new TojiCombat.Step(4, actor -> {
            LivingEntity t = resolveTarget(actor, id, 6.0);
            if (t == null) return;
            TojiCombat.broadcastSlash(actor, t.position().add(0, 1.0, 0), dirTo(actor, t), TojiFx.SLASH_AIR_PLUNGE, 12, 3.8);
            hit(actor, t, C19B, 0.6, 0, 12);
            t.setDeltaMovement(0, -0.95, 0);
            t.hurtMarked = true;
        }));
        return true;
    }

    /** 20. 暴君处决：升级为 8 刻极压迫感蓄势慢刀 → 封回复必杀重砸。 */
    private static boolean execute(ServerPlayer p) {
        LivingEntity target = TojiQte.approach(p, 3.8);
        if (target == null) return false;
        int id = target.getId();
        Curse.data(p).putInt(TojiQte.K_COUNT, 0);
        Curse.data(p).putLong(TojiQte.K_IFRAME, TojiQte.now(p) + 16);
        fx(p, 20, target.position());
        TojiCombat.broadcastWindup(p, p.position().add(0, 1.2, 0), dirTo(p, target), TojiFx.WINDUP_FULL_FLASH, 8, 100);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.TRIDENT_RETURN,
            SoundSource.PLAYERS, 1.0f, 0.7f);
        say(p, "暴君处决 · 蓄势裁断…");

        TojiCombat.schedule(p, 16, 0, new TojiCombat.Step(8, actor -> {
            LivingEntity t = resolveTarget(actor, id, 6.5);
            if (t == null) return;
            double amount = Math.max(1, t.getMaxHealth() * C20);
            float before = t.getHealth();
            TojiCombat.broadcastSlash(actor, t.position().add(0, 1.1, 0), dirTo(actor, t), TojiFx.SLASH_SLOW_CLEAVE, 18, 4.8);
            hit(actor, t, amount, 1.2, 1.0, 60);
            if (t.getHealth() < before) TojiQte.data(t).putLong("TojiNoHeal", TojiQte.now(t) + 200);
            TojiQte.dust(actor.serverLevel(), t.position(), 3.6);
            actor.serverLevel().playSound(null, t.blockPosition(), SoundEvents.ANVIL_LAND,
                SoundSource.PLAYERS, 0.6f, 0.5f);
            say(actor, "暴君处决 · 封回复");
        }));
        return true;
    }

    // ── 结算/特效工具 ────────────────────────────────────
    private static LivingEntity resolveTarget(ServerPlayer p, int entityId, double maxDist) {
        if (p.serverLevel().getEntity(entityId) instanceof LivingEntity living && living.isAlive()
            && CombatSettings.canHit(p, living) && living.distanceToSqr(p) <= maxDist * maxDist) {
            return living;
        }
        return TojiQte.target(p, maxDist);
    }

    private static Vec3 dirTo(ServerPlayer p, LivingEntity target) {
        Vec3 d = target.position().subtract(p.position()).multiply(1, 0, 1);
        if (d.lengthSqr() < 0.01) {
            Vec3 look = p.getLookAngle().multiply(1, 0, 1);
            return look.lengthSqr() > 0.01 ? look.normalize() : new Vec3(0, 0, 1);
        }
        return d.normalize();
    }

    private static void miss(ServerPlayer p, int combo) {
        p.displayClientMessage(Component.literal("连招 " + combo + "：附近没有可打的目标")
            .withStyle(ChatFormatting.GRAY), true);
    }

    private static void say(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.RED), true);
    }

    private static void fx(ServerPlayer p, int combo, Vec3 at) {
        Network.send(p.serverLevel(), new Network.Effect(TojiFx.COMBO, p.getId(), at, p.getLookAngle(),
            combo, 16, 0));
    }

    /** 命中结算：伤害 ×完美闪避倍率，清受击无敌帧防止多段被吞，可选临时破甲。 */
    public static void hit(ServerPlayer p, LivingEntity target, double damage, double knockback,
                           double armorIgnore, int stun) {
        if (!CombatSettings.canHit(p, target) || DomainClash.active(p) || DomainClash.active(target)) return;
        double mult = TojiQte.consumeNextHit(p);
        double amount = damage * mult;
        target.invulnerableTime = 0;
        if (armorIgnore > 0) armorBreak(target, armorIgnore, TojiRules.ARMOR_BREAK_TICKS);
        if (!CombatSettings.hurt(p, target, p.damageSources().playerAttack(p), (float) amount)) return;
        if (knockback > 0) {
            Vec3 push = target.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(knockback);
            var motion = target.getDeltaMovement();
            double vy = Math.min(0.9, Math.max(0.15, push.y + 0.3) + Math.max(0, motion.y));
            target.setDeltaMovement(motion.x + push.x, vy, motion.z + push.z);
            target.hurtMarked = true;
        }
        if (stun > 0) TojiQte.stun(p, target, stun);
        p.serverLevel().playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT,
            SoundSource.PLAYERS, 0.85f, 0.9f);
    }

    /** 临时削减护甲（比例，到期由 TojiCombat 自动清理）。 */
    public static void armorBreak(LivingEntity target, double fraction, int ticks) {
        var attribute = target.getAttribute(Attributes.ARMOR);
        if (attribute == null) return;
        var id = java.util.UUID.nameUUIDFromBytes(("TojiArmorBreak" + target.getUUID()).getBytes());
        attribute.removeModifier(id);
        attribute.addTransientModifier(new AttributeModifier(id, "破甲",
            -Math.max(0, attribute.getValue()) * fraction, AttributeModifier.Operation.ADDITION));
        TojiCombat.registerArmorBreak(target, id, target.level().getGameTime() + Math.max(10, ticks));
    }

    private static boolean wallBehind(ServerPlayer p, LivingEntity target) {
        Vec3 away = target.position().subtract(p.position()).multiply(1, 0, 1).normalize();
        var pos = net.minecraft.core.BlockPos.containing(target.position().add(away.scale(1.2)));
        for (int i = 0; i < 2; i++) {
            var at = pos.above(i);
            if (!p.serverLevel().getBlockState(at).getCollisionShape(p.serverLevel(), at).isEmpty()) return true;
        }
        return false;
    }

    private TojiCombos() {}

    /** 替身（夺命挡箭牌）的短生命周期记录。 */
    static final class CompoundTagHolder {
        static void hold(ServerPlayer p, LivingEntity shield) {
            Curse.data(p).putInt("TojiHostage", shield == null ? -1 : shield.getId());
        }
    }
}
