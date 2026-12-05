package character.kurisu;

/** 来栖华的特效号：PLAY/STOP 驱动 Photon 时间轴与自绘层，HUD 同步理智。 */
public final class KurisuFx {
    /** 粒子时间轴：size=技能号，seed=变体（{@link KurisuHorn#V_READY} 等）。 */
    public static final int PLAY=800, STOP=801, HUD=802;
    /** 长按咏唱：背后羽翼 + 金色包裹（自绘层，owner=玩家 id）。 */
    public static final int WINGS=803;
    /** 松手圣光柱：地面金色法阵 + 天空裂口（自绘层，position=落点）。 */
    public static final int PILLAR=804;
    /** Unique authoritative combat FX (805–818); see KurisuCombat.fx() payloads. */
    public static final int BAPTISM=805, FLAME=806, SPEARS=807, GATE=808, SWORD=809,
        THUNDER=810, STORM=811, EXECUTE=812, SUPPER_MARK=813, SUPPER_BLAST=814,
        DOMAIN=815, DOMAIN_SYNC=816, PURE_MELEE=817, HIT=818,
        SIN_SMOKE=819, SPEAR_PIN=820, GATE_EAT=821, SWORD_HIT=822, SIN_HALO=823, FEATHERS=824;
    public static final int FIRST=PLAY, LAST=FEATHERS;
    private KurisuFx() {}
}
