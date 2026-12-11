package cn.blockforge.generated.nnnnr1201forge2;

import character.CharacterClient;
import character.CharacterPackets;
import character.toji.TojiQte;
import character.toji.TojiRules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

/**
 * 伏黑甚尔客户端输入接管（仅选中甚尔且无界面打开时生效，绝不干扰其他角色与方块挖掘）：
 *
 * <ul>
 *   <li><b>魂游 6 段平 A</b>：非挖方块、非持万里之锁时，按下左键 0 延迟推进 1A→2A→3A(三连)→4A→5A(加攻)→6A(终极重击)；</li>
 *   <li><b>段数一键派生</b>：打出任意段数（1A~6A）后的连段窗口内，单按 K / R / H / G / J 直接触发该段专属连招；</li>
 *   <li><b>自由控时慢刀 & 虚晃变招</b>：长按 K（≥0.25s）自由蓄势慢刀；蓄势期间按 空格 / J / 左键 瞬间虚晃闪步变招；</li>
 *   <li><b>完美闪避红光 QTE</b>：完整保留原版红光预警闪避（空格/Shift+空格/Ctrl）与 24 条序列连招兼容。</li>
 * </ul>
 */
public final class TojiQteClient {
    private static long windowUntil;
    private static long leftPressedAt;
    private static boolean leftHolding;
    private static boolean leftChargeSent;
    private static long kPressedAt;
    private static boolean kHolding;
    private static boolean kChargeSent;
    private static int airPresses;

    private static boolean isTojiReady() {
        var mc = Minecraft.getInstance();
        return mc.level != null && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator()
            && mc.screen == null && mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed()
            && CharacterClient.toji();
    }

    public static boolean active() {
        if (!isTojiReady()) return false;
        var mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getGameTime() < windowUntil;
    }

    static boolean isAimingBlock() {
        var mc = Minecraft.getInstance();
        return mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
    }

    /** 收到服务端的窗口/连招节奏包时延长本地接管时间。 */
    static void extend(long ticks) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        windowUntil = Math.max(windowUntil, mc.level.getGameTime() + ticks);
    }

    static void reset() {
        windowUntil = 0;
        leftHolding = false;
        leftChargeSent = false;
        kHolding = false;
        kChargeSent = false;
        airPresses = 0;
    }

    /** 返回 true 表示这次按键已被甚尔系统吃掉。 */
    public static boolean key(int key, int action, int mods) {
        if (!isTojiReady()) return false;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || mc.level == null) return false;
        long now = mc.level.getGameTime();
        int stage = TojiQteVisuals.currentStageLocal();

        // 1. 慢刀蓄势中：按下空格或 J 立刻触发「虚晃闪步·快刀变招」
        if (action == GLFW.GLFW_PRESS && TojiQteVisuals.isChargingLocal()
            && (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_J)) {
            kHolding = false;
            kChargeSent = false;
            leftHolding = false;
            leftChargeSent = false;
            sendPhysical(TojiRules.KIND_FEINT_CANCEL);
            return true;
        }

        // 2. K 键：长按进自由控时慢刀蓄势；短按在 1A~6A 段数窗内始终触发段数 K 派生（不再被红光预警吞掉！）
        if (key == GLFW.GLFW_KEY_K) {
            if (action == GLFW.GLFW_PRESS) {
                kHolding = true;
                kChargeSent = false;
                kPressedAt = now;
                return true;
            }
            if (action == GLFW.GLFW_RELEASE && kHolding) {
                kHolding = false;
                if (kChargeSent) {
                    kChargeSent = false;
                    sendPhysical(TojiRules.KIND_CHARGE_RELEASE);
                } else if (stage > 0) {
                    sendPhysical(TojiRules.KIND_STAGE_BRANCH_K);
                } else if (active()) {
                    sendQte(TojiQte.HEAVY);
                } else {
                    sendPhysical(TojiRules.KIND_FAST_STRIKE);
                }
                return true;
            }
            return kHolding;
        }

        // 3. 处于 1A~6A 平 A 段数窗内 → H / G / J 始终一键触发当前段数专属派生连招（哪怕靠近敌对生物亮红光也不打断！）
        if (stage > 0 && action != GLFW.GLFW_RELEASE) {
            if (action == GLFW.GLFW_REPEAT) {
                return key == GLFW.GLFW_KEY_H || key == GLFW.GLFW_KEY_G || key == GLFW.GLFW_KEY_J;
            }
            int branch = switch (key) {
                case GLFW.GLFW_KEY_H -> TojiRules.KIND_STAGE_BRANCH_H;
                case GLFW.GLFW_KEY_G -> TojiRules.KIND_STAGE_BRANCH_G;
                case GLFW.GLFW_KEY_J -> TojiRules.KIND_STAGE_BRANCH_J;
                default -> -1;
            };
            if (branch > 0) {
                sendPhysical(branch);
                return true;
            }
        }

        // 4. 其余按键仅在 QTE / 战斗节奏窗口内接管，常态外绝不碰原版按键（J 仍可开个人线）
        if (!active() || action == GLFW.GLFW_RELEASE) return false;
        if (action == GLFW.GLFW_REPEAT) return true;
        int token = switch (key) {
            case GLFW.GLFW_KEY_SPACE -> {
                if (player.onGround()) {
                    yield (mods & GLFW.GLFW_MOD_SHIFT) != 0 ? TojiQte.BACKSTEP : TojiQte.DODGE;
                }
                yield airPresses++ == 0 ? TojiQte.AIR_DODGE : TojiQte.MOBILITY;
            }
            case GLFW.GLFW_KEY_LEFT_CONTROL -> TojiQte.SLIDE;
            case GLFW.GLFW_KEY_G -> TojiQte.GRAB;
            case GLFW.GLFW_KEY_H -> TojiQte.WEAPON_YUYUN;
            case GLFW.GLFW_KEY_J -> TojiQte.MOBILITY;
            default -> -1;
        };
        if (token < 0) return false;
        sendQte(token);
        return true;
    }

    /** 鼠标左键：非挖方块、非持万里之锁时，无论是否靠近红光预警生物，一律 0 延迟推进魂游 6A（1A~6A）；蓄势中一键变招。 */
    public static boolean mouse(int button, int action, int mods) {
        if (!isTojiReady() || ThousandMileChainClient.holding()) return false;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return false;
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;

        // 对准方块 → 放行原版挖矿/交互
        if (isAimingBlock() && !leftHolding) return false;

        // 慢刀蓄势期间按左键（非左键自身蓄势）→ 一键虚晃变招快刺
        if (action == GLFW.GLFW_PRESS && TojiQteVisuals.isChargingLocal() && !leftChargeSent) {
            kHolding = false;
            kChargeSent = false;
            sendPhysical(TojiRules.KIND_FEINT_CANCEL);
            return true;
        }

        // 全场景（对准生物、近身贴脸、红光预警内、完美闪避后）：左键按下瞬间 0 延迟推进魂游 6 段平 A！
        if (action == GLFW.GLFW_PRESS) {
            sendPhysical(TojiRules.KIND_NORMAL_ATTACK);
            return true;
        }
        return false;
    }

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !isTojiReady()) {
            if (kChargeSent || leftChargeSent) sendPhysical(TojiRules.KIND_CHARGE_RELEASE);
            reset();
            return;
        }
        long now = mc.level.getGameTime();
        if (kHolding && !kChargeSent && now - kPressedAt >= TojiRules.CHARGE_START_TICKS) {
            kChargeSent = true;
            sendPhysical(TojiRules.KIND_CHARGE_START);
        }
        if (leftHolding && !leftChargeSent && now - leftPressedAt >= TojiRules.CHARGE_START_TICKS + 1) {
            leftChargeSent = true;
            sendPhysical(TojiRules.KIND_CHARGE_START);
        }
        if (!active()) {
            airPresses = 0;
        } else if (mc.player != null && mc.player.onGround()) {
            airPresses = 0;
        }
    }

    private static void sendQte(int token) {
        TojiQteVisuals.noteToken(token);
        Network.CHANNEL.sendToServer(new CharacterPackets.Physical(100 + token));
    }

    private static void sendPhysical(int kind) {
        Network.CHANNEL.sendToServer(new CharacterPackets.Physical(kind));
    }

    private TojiQteClient() {}
}
