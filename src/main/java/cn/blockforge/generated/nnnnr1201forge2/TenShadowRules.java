package cn.blockforge.generated.nnnnr1201forge2;

/** 十影的纯数值规则；索引同时用于存档、网络和界面，不随显示顺序变化。 */
public final class TenShadowRules {
    public static final int BLACK=0,WHITE=1,TOTALITY=2,NUE=3,TOAD=4,SERPENT=5,ELEPHANT=6,RABBIT=7,DEER=8,OX=9,TIGER=10,COUNT=11;
    public static final int INITIAL=(1<<BLACK)|(1<<WHITE),ALL=(1<<COUNT)-1;
    public static final int BALANCE_VERSION=132,MEGUMI_KINDS=2,OX_AIM_TICKS=18,OX_CHARGE_TICKS=54,OX_RECOVERY_TICKS=36;
    public static final String[] IDS={"dog_black","dog_white","dog_totality","nue","toad","serpent","elephant","rabbit","deer","ox","tiger"};
    public static final String[] NAMES={"玉犬黑","玉犬白","玉犬浑","鵺","虾蟇","大蛇","满象","脱兔","円鹿","贯牛","虎葬"};
    public static final String[] DETAILS={
        "影跃突袭+强力撕咬；黑白玉犬可同时在场，战死自动继承为玉犬浑",
        "高速影跃游击；55格广域侦察标记所有生物并协同突袭",
        "继承黑白玉犬之力：高血高攻、影跃黑金破甲裂爪（无视65%护甲）+凋零流血",
        "高空盘旋召唤苍白电紫连锁天雷风暴（附带麻痹）并俯冲电击",
        "影舌螺旋拉拽+双向定身2.5秒打断动作；最多同时5只",
        "高生命高护甲；周期潜影破土冲天咬噬（高抛+剧毒虚弱）并嘲讽周围敌人",
        "高压立体水瀑炮与震地重踏巨浪交替，附带强击退与大范围冲击波",
        "薄血影雾诱敌：周期释放黑影迷雾致盲并减速近敌，每批1至30只无上限",
        "反转正能量结界：每秒自疗并治疗50格内主人4点、驱散主人负面状态并灼烧近身咒灵",
        "猩黑影焰蓄力直线冲撞，沿途引爆震地波并击飞穿阵，最高3.5倍毁灭伤害",
        "狂暴高攻高速厚血，释放黑红交叉范围裂爪；每秒维持120咒力"};
    private static final double[] HEALTH={55,45,130,85,55,220,220,4,140,170,240};
    private static final double[] DAMAGE={8,6,18,10,4,9,20,0,0,14,24};
    private static final double[] SPEED={.34,.38,.74,.34,.27,.22,.22,.38,0,.40,.42};
    private static final double[] ARMOR={4,3,8,4,3,16,10,0,6,10,10};
    private static final int[] DURATION={240,240,300,240,180,300,200,180,240,200,200};
    private static final int[] COST={60,60,120,150,80,200,480,6,260,240,420};
    public static boolean valid(int kind){return kind>=0&&kind<COUNT;}
    public static boolean dog(int kind){return kind==BLACK||kind==WHITE;}
    public static boolean canSummon(int mask,int kind,int active){return valid(kind)&&(mask&(1<<kind))!=0&&active<limit(kind);}
    public static boolean megumiCanAdd(int activeMask,int kind){return valid(kind)&&((activeMask&(1<<kind))!=0||Integer.bitCount(activeMask&ALL)<MEGUMI_KINDS);}
    public static int lethalMegumiPhase(int phase){return phase<2?2:3;}
    public static boolean megumiChant(int phase,float health,float maximum){return phase==1&&maximum>0&&health<=maximum*.05f;}
    public static float megumiRecovery(float maximum){return maximum*.10f;}
    public static int chantAfter(int ticks){return Math.max(0,ticks-1);}
    public static int mask(int saved,boolean fused){return fused?((saved|INITIAL|(1<<TOTALITY))&~INITIAL):(saved|INITIAL)&~(1<<TOTALITY);}
    public static int limit(int kind){return kind==RABBIT?Integer.MAX_VALUE:kind==TOAD?5:1;}
    public static int batch(int kind,int count){return kind==RABBIT?Math.max(1,Math.min(30,count)):1;}
    public static int duration(int kind){return DURATION[kind]*20;}
    public static int cost(int kind){return COST[kind];}
    public static double growth(int stage){return 1+Math.max(0,Math.min(10,stage))*.10;}
    public static double health(int kind,int stage,boolean pack){return HEALTH[kind]*growth(stage)*(pack?30:1);}
    public static double damage(int kind,int stage,boolean pack){return DAMAGE[kind]*growth(stage)*(pack?8:1);}
    public static double speed(int kind,int stage){return SPEED[kind]*(1+Math.max(0,Math.min(10,stage))*.015);}
    public static double armor(int kind){return ARMOR[kind];}
    public static double oxMultiplier(double distance){return 1+Math.min(2.5,Math.max(0,distance)*.065);}
    public static boolean oxFinished(int ticks,double distance,boolean collision){return ticks<=0||distance>=44||collision;}
    public static float deerHeal(){return 4;}
    public static boolean deerAuraRange(double distanceSqr){return distanceSqr>=0&&distanceSqr<=64;}
    public static float deerAuraDamage(int stage,boolean pack){return (float)(4*growth(stage)*(pack?8:1));}
    public static double megumiHealth(boolean pack){return pack?60000:750;}
    private TenShadowRules(){}
}
