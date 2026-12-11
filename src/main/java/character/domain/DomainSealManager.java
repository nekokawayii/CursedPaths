package character.domain;

import cn.blockforge.generated.nnnnr1201forge2.Authority;
import cn.blockforge.generated.nnnnr1201forge2.CastFeedback;
import cn.blockforge.generated.nnnnr1201forge2.Curse;
import cn.blockforge.generated.nnnnr1201forge2.DomainClash;
import cn.blockforge.generated.nnnnr1201forge2.MaidBridge;
import cn.blockforge.generated.nnnnr1201forge2.Network;
import cn.blockforge.generated.nnnnr1201forge2.PrisonSystem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 全角色统一的「领域展开 3–5 秒结印前摇」服务端状态机（零客户端依赖，专用服务端安全）。
 *
 * <p>除宿傩「伏魔御厨子」（沿用专属 4.0 秒 `Skills` + `SukunaDomainVisuals` 全套 3D 演出）外，
 * 其余所有领域均通过本类统一执行 3.3–4.0 秒结印时间轴：
 * <ol>
 *   <li>0 → freezeTicks（2.4–3.0 秒）：双手合印（五条悟保留单手印）、移速归零冻结、心跳与血色红框/黑边/FOV 收紧渐强；</li>
 *   <li>freezeTicks → openTicks（最后 1.0 秒暴风眼临界停顿）：解冻但保持手势与临界字幕提示、深渊吸气与临爆压暗；</li>
 *   <li>第 openTicks 刻：执行真实领域展开回调（自动包在 {@link DomainClash#counterCast} 中兼容领域对拼），
 *       同时广播全屏爆发特效包（大字字幕、猩红横斩光刃、地震级震屏、FOV 弹开、白红闪光与空间斜切）。</li>
 * </ol>
 * 结印途中再次按下同一领域键可随时取消结印并立即解冻。</p>
 */
public final class DomainSealManager {
    /** 全领域通用演出号段（870–874），全仓无冲突。 */
    public static final int FIRST = 870;
    public static final int FX_SEAL_START = 870;
    public static final int FX_SEAL_EYE = 871;
    public static final int FX_SEAL_CANCEL = 872;
    public static final int FX_DOMAIN_BURST = 873;
    public static final int FX_SEAL_POSE = 874;
    public static final int LAST = 874;

    // ------------------------------------------------------------ 全领域代码表（两端共用，保证字幕精准对应）
    public static final int CODE_GENERIC = 0;
    public static final int CODE_VOID = 1;          // 五条悟 · 无量空处（4.0s / 80t）
    public static final int CODE_JOGO = 2;          // 漏壶 · 盖棺铁围山（4.0s / 80t）
    public static final int CODE_HAKARI = 3;        // 秤金次 · 坐杀博徒（3.3s / 66t，贴合极速展开但仍在 3–5s 内）
    public static final int CODE_YUKI = 4;          // 九十九由基 · 星轨坠亡（4.0s / 80t）
    public static final int CODE_HIGURUMA = 5;      // 日车宽见 · 诛伏赐死（3.6s / 72t）
    public static final int CODE_YUTA = 6;          // 乙骨忧太 · 真赝相爱（4.0s / 80t）
    public static final int CODE_NAOYA = 7;         // 禅院直哉 · 时胞月宫殿（3.8s / 76t）
    public static final int CODE_RYU = 8;           // 石流龙 · 打上花火（4.0s / 80t）
    public static final int CODE_URAUME = 9;        // 里梅 · 霜天宫殿（4.0s / 80t）
    public static final int CODE_BLOOD = 10;        // 胀相/赤血 · 血之领域·胎海（4.0s / 80t）
    public static final int CODE_MAHITO = 11;       // 真人 · 自闭圆顿裹（4.0s / 80t）
    public static final int CODE_KURISU = 12;       // 来栖华 · 天国之门（4.0s / 80t）
    public static final int CODE_IWATE = 13;        // 虎杖/守护者 · 岩手观光（4.0s / 80t）
    public static final int CODE_SHRINE_KING = 14;  // 领域王调用的伏魔御厨子（4.0s / 80t，展开时由 SukunaDomainFx 接管爆发）
    public static final int CODE_MEGUMI = 15;       // 伏黑惠 · 嵌合暗翳庭（3.6s / 72t）

    private static final UUID UNIVERSAL_SEAL_SLOW = UUID.fromString("9e4b2c1a-7f38-4b0e-a215-6c8d3e4f9a12");

    private static final class Entry {
        final ServerPlayer owner;
        final ServerLevel level;
        final int skillId;
        final int code;
        final long start;
        final int freezeTicks;
        final int openTicks;
        final Runnable onOpen;

        Entry(ServerPlayer owner, int skillId, int code, int freezeTicks, int openTicks, Runnable onOpen) {
            this.owner = owner;
            this.level = owner.serverLevel();
            this.skillId = skillId;
            this.code = code;
            this.start = level.getGameTime();
            this.freezeTicks = freezeTicks;
            this.openTicks = openTicks;
            this.onOpen = onOpen;
        }
    }

    private static final Map<UUID, Entry> SEALS = new HashMap<>();

    /** 每个领域的结印总时长（全部严格落在 3–5 秒即 60–100 刻之间）。 */
    public static int openTicks(int code) {
        return switch (code) {
            case CODE_HAKARI -> 66;     // 3.3 秒
            case CODE_HIGURUMA, CODE_MEGUMI -> 72;   // 3.6 秒
            case CODE_NAOYA -> 76;      // 3.8 秒
            default -> 80;              // 4.0 秒（与宿傩伏魔御厨子同节奏）
        };
    }

    /** 每个领域的移动冻结时长（留出最后 18–20 刻作「暴风眼」临界停顿）。 */
    public static int freezeTicks(int code) {
        return switch (code) {
            case CODE_HAKARI -> 48;     // 2.4 秒冻结 + 0.9 秒临界
            case CODE_HIGURUMA, CODE_MEGUMI -> 52;   // 2.6 秒冻结 + 1.0 秒临界
            case CODE_NAOYA -> 56;      // 2.8 秒冻结 + 1.0 秒临界
            default -> 60;              // 3.0 秒冻结 + 1.0 秒临界
        };
    }

    /** 客户端大字副标题使用的领域显示名（带全角间隔，与伏魔御厨子排版统一）。 */
    public static String spacedTitle(int code) {
        return switch (code) {
            case CODE_VOID -> "无  量  空  处";
            case CODE_JOGO -> "盖  棺  铁  围  山";
            case CODE_HAKARI -> "坐  杀  博  徒";
            case CODE_YUKI -> "星  轨  坠  亡";
            case CODE_HIGURUMA -> "诛  伏  赐  死";
            case CODE_YUTA -> "真  赝  相  爱";
            case CODE_NAOYA -> "时  胞  月  宫  殿";
            case CODE_RYU -> "打  上  花  火";
            case CODE_URAUME -> "霜  天  宫  殿";
            case CODE_BLOOD -> "血  之  领  域  ·  胎  海";
            case CODE_MAHITO -> "自  闭  圆  顿  裹";
            case CODE_KURISU -> "天  国  之  门";
            case CODE_IWATE -> "岩  手  观  光";
            case CODE_SHRINE_KING -> "伏  魔  御  厨  子";
            case CODE_MEGUMI -> "嵌  合  暗  翳  庭";
            default -> "领  域  展  开";
        };
    }

    /** 动作栏短名称。 */
    public static String shortName(int code) {
        return switch (code) {
            case CODE_VOID -> "无量空处";
            case CODE_JOGO -> "盖棺铁围山";
            case CODE_HAKARI -> "坐杀博徒";
            case CODE_YUKI -> "星轨坠亡";
            case CODE_HIGURUMA -> "诛伏赐死";
            case CODE_YUTA -> "真赝相爱";
            case CODE_NAOYA -> "时胞月宫殿";
            case CODE_RYU -> "打上花火";
            case CODE_URAUME -> "霜天宫殿";
            case CODE_BLOOD -> "血之领域·胎海";
            case CODE_MAHITO -> "自闭圆顿裹";
            case CODE_KURISU -> "天国之门";
            case CODE_IWATE -> "岩手观光";
            case CODE_SHRINE_KING -> "伏魔御厨子";
            case CODE_MEGUMI -> "嵌合暗翳庭";
            default -> "领域展开";
        };
    }

    /** 根据角色 ID 与自定义技能号识别领域编码；返回 -1 表示不是需要通用结印的领域技能。 */
    public static int resolveCustomDomain(String roleId, int skillId) {
        if (roleId == null) return -1;
        return switch (roleId) {
            case "jogo" -> skillId == character.jogo.JogoSkills.DOMAIN ? CODE_JOGO : -1;
            case "hakari" -> skillId == character.hakari.HakariSkills.DOMAIN ? CODE_HAKARI : -1;
            case "yuki" -> skillId == character.yuki.YukiSkills.DOMAIN ? CODE_YUKI : -1;
            case "higuruma" -> skillId == character.higuruma.HigurumaSkills.DOMAIN ? CODE_HIGURUMA : -1;
            case "yuta" -> skillId == character.yuta.YutaSkills.DOMAIN ? CODE_YUTA : -1;
            case "naoya" -> skillId == character.naoya.NaoyaSkills.DOMAIN ? CODE_NAOYA : -1;
            case "ryu" -> skillId == character.ryu.RyuSkills.DOMAIN ? CODE_RYU : -1;
            case "uraume" -> skillId == character.uraume.UraumeSkills.DOMAIN ? CODE_URAUME : -1;
            case "mahito" -> skillId == 2101 ? CODE_MAHITO : -1;
            case "kurisu" -> skillId == character.kurisu.KurisuSkills.DOMAIN ? CODE_KURISU : -1;
            case "megumi" -> skillId == character.megumi.MegumiSkills.DOMAIN ? CODE_MEGUMI : -1;
            case "domainking" -> switch (skillId) {
                case character.domainking.DomainKingSkills.JOGO_DOMAIN -> CODE_JOGO;
                case character.domainking.DomainKingSkills.VOID -> CODE_VOID;
                case character.domainking.DomainKingSkills.SHRINE -> CODE_SHRINE_KING;
                case character.domainking.DomainKingSkills.BLOOD -> CODE_BLOOD;
                case character.domainking.DomainKingSkills.YUTA -> CODE_YUTA;
                case character.domainking.DomainKingSkills.SELF_EMBRYO -> CODE_MAHITO;
                default -> -1; // 2005 简易领域·捌 不是真领域，不走结印
            };
            default -> character.mainline.Mainline.domainSkill(roleId, skillId) ? CODE_GENERIC : -1;
        };
    }

    public static boolean sealing(ServerPlayer p) {
        return p != null && SEALS.containsKey(p.getUUID());
    }

    public static boolean sealingSkill(ServerPlayer p, int skillId) {
        if (p == null) return false;
        Entry e = SEALS.get(p.getUUID());
        return e != null && e.skillId == skillId;
    }

    private static void send(ServerPlayer p, int kind, Vec3 pos, Vec3 dir, float size, int life, long seed) {
        Network.send(p.serverLevel(), new Network.Effect(kind, p.getId(), pos, dir, size, life, seed).fromCaster(p));
    }

    private static boolean usesCustomSealPose(int code) {
        return switch (code) {
            case CODE_JOGO, CODE_HAKARI, CODE_YUTA, CODE_RYU, CODE_BLOOD, CODE_MAHITO, CODE_KURISU -> true;
            default -> false;
        };
    }

    private static void pose(ServerPlayer p, int code, int life) {
        if (code == CODE_HIGURUMA) {
            return; // 日车宽见：领域展开无手势
        }
        if (code == CODE_VOID) {
            send(p, 71, p.position(), p.getLookAngle(), 7f, life, 7L);
            return;
        }
        if (usesCustomSealPose(code)) {
            send(p, FX_SEAL_POSE, p.position(), p.getLookAngle(), code, life, code);
            return;
        }
        // 九十九、直哉、里梅、虎杖、宿傩等保留原版双手合印姿态（kind=70, size=5）
        send(p, 70, p.position(), p.getLookAngle(), 5f, life, 5L);
    }

    private static void freeze(ServerPlayer p) {
        var attr = MaidBridge.body(p).getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        attr.removeModifier(UNIVERSAL_SEAL_SLOW);
        attr.addTransientModifier(new AttributeModifier(UNIVERSAL_SEAL_SLOW, "universal_domain_seal", -1.0, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private static void unfreeze(ServerPlayer p) {
        var attr = MaidBridge.body(p).getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null && attr.getModifier(UNIVERSAL_SEAL_SLOW) != null) {
            attr.removeModifier(UNIVERSAL_SEAL_SLOW);
        }
    }

    /** 启动通用 3–5 秒领域结印；若拥有瞬发权限（Authority.instant）则直接展开并播爆发字幕。 */
    public static void start(ServerPlayer p, int skillId, int code, Runnable onOpen) {
        if (p == null || onOpen == null) return;
        if (Authority.instant(p)) {
            executeOpen(p, code, onOpen);
            return;
        }
        int open = openTicks(code);
        int freeze = freezeTicks(code);
        SEALS.put(p.getUUID(), new Entry(p, skillId, code, freeze, open, onOpen));
        freeze(p);
        pose(p, code, open + 10);
        playSealStartSounds(p);
        send(p, FX_SEAL_START, p.position(), p.getLookAngle(), freeze, open, code);
        String secText = String.format(java.util.Locale.ROOT, "%.1f", open / 20.0);
        CastFeedback.tell(p, shortName(code) + " · 结印中（" + secText + " 秒后展开）· 再按释放键取消");
    }

    /** 取消正在进行的通用结印。 */
    public static boolean cancel(ServerPlayer p, String reason) {
        if (p == null) return false;
        Entry e = SEALS.remove(p.getUUID());
        if (e == null) return false;
        unfreeze(p);
        pose(p, e.code, 0);
        send(p, FX_SEAL_CANCEL, p.position(), Vec3.ZERO, 0f, 1, e.code);
        if (reason != null && !reason.isEmpty()) {
            CastFeedback.tell(p, shortName(e.code) + " · 结印取消（" + reason + "）");
        }
        return true;
    }

    // ------------------------------------------------------------ 给 Skills.java（五条悟无量空处）复用的外部前摇/爆发广播
    public static void notifyExternalSealStart(ServerPlayer p, int code, int freeze, int open) {
        playSealStartSounds(p);
        send(p, FX_SEAL_START, p.position(), p.getLookAngle(), freeze, open, code);
    }

    public static void notifyExternalSealTick(ServerPlayer p, long age, int code, int freeze, int open) {
        playSealTickSounds(p, age, freeze, open, code);
    }

    public static void notifyExternalSealCancel(ServerPlayer p, int code) {
        send(p, FX_SEAL_CANCEL, p.position(), Vec3.ZERO, 0f, 1, code);
    }

    public static void notifyExternalBurst(ServerPlayer p, int code) {
        if (DomainClash.active(p)) return;
        playBurstSounds(p);
        send(p, FX_DOMAIN_BURST, p.position(), p.getLookAngle(), 40f, 74, code);
    }

    private static void playSealStartSounds(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.3f, 0.56f);
        level.playSound(null, p.blockPosition(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 1.4f, 0.46f);
    }

    private static void playSealTickSounds(ServerPlayer p, long age, int freeze, int open, int code) {
        ServerLevel level = p.serverLevel();
        if (age == 20L) {
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.6f, 0.66f);
        } else if (age == 40L && 40 < freeze) {
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.9f, 0.78f);
            level.playSound(null, p.blockPosition(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 1.1f, 0.52f);
        } else if (age == freeze) {
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_NEARBY_CLOSEST, SoundSource.PLAYERS, 2.6f, 0.50f);
            int rem = Math.max(4, open - freeze);
            send(p, FX_SEAL_EYE, p.position(), p.getLookAngle(), rem, rem, code);
        } else if (age == open - 4L) {
            level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.5f, 0.45f);
        }
    }

    private static void playBurstSounds(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 at = p.position();
        level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2.8f, 0.54f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.8f, 0.48f);
    }

    private static void executeOpen(ServerPlayer p, int code, Runnable onOpen) {
        try {
            DomainClash.counterCast(p, () -> {
                onOpen.run();
                return true;
            });
        } catch (Throwable t) {
            com.mojang.logging.LogUtils.getLogger().error("[领域结印] 展开回调执行失败 code={}", code, t);
            return;
        }
        // 领域王调用的伏魔御厨子已由 SukunaDomainFx.onDomainOpen 播专属爆发演出，避免重影大字
        if (code != CODE_SHRINE_KING && !DomainClash.active(p)) {
            playBurstSounds(p);
            send(p, FX_DOMAIN_BURST, p.position(), p.getLookAngle(), 40f, 74, code);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SEALS.isEmpty()) return;
        for (Entry entry : List.copyOf(SEALS.values())) {
            ServerPlayer p = entry.owner;
            if (!SEALS.containsKey(p.getUUID())) continue;
            long now = entry.level.getGameTime();
            long age = now - entry.start;
            if (!p.isAlive() || p.isRemoved() || p.serverLevel() != entry.level
                || !MaidBridge.body(p).isAlive()
                || PrisonSystem.locked(p) || Curse.severed(p) || DomainClash.active(p)) {
                cancel(p, null);
                continue;
            }
            if (age < entry.freezeTicks) {
                freeze(p);
            } else {
                unfreeze(p);
            }
            if (age > 0 && age < entry.openTicks) {
                playSealTickSounds(p, age, entry.freezeTicks, entry.openTicks, entry.code);
            }
            if (age >= entry.openTicks) {
                SEALS.remove(p.getUUID());
                unfreeze(p);
                pose(p, entry.code, 0);
                executeOpen(p, entry.code, entry.onOpen);
            }
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) cancel(p, null);
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent e) {
        for (Entry entry : List.copyOf(SEALS.values())) {
            unfreeze(entry.owner);
        }
        SEALS.clear();
    }

    private DomainSealManager() {}
}
