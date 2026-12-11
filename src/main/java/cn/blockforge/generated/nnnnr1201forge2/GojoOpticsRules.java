package cn.blockforge.generated.nnnnr1201forge2;

/** 光学数值规则：Java 与着色器共享参数，供无窗口回归验证。 */
public final class GojoOpticsRules {
    public static final float LENS_SCALE=1.26f;
    public static float radius(float projectionY,float size,float clipW){
        if(!Float.isFinite(projectionY)||!Float.isFinite(size)||!Float.isFinite(clipW)||clipW<=.05f||size<=0)return 0;
        return Math.min(1.8f,Math.abs(projectionY*size*LENS_SCALE/clipW)*.5f);
    }
    /** 纯爱因斯坦环弯曲权重：仅在爱因斯坦环附近（r≈1.05）产生极窄环状背景偏折，球内与外围均为 0。 */
    public static double bend(double radius){
        if(!Double.isFinite(radius)||radius<=.55||radius>=1.65)return 0;
        double d=(radius-1.05)/0.18;
        return 0.42*Math.exp(-d*d);
    }
    public static boolean background(double surface,double light,double size,boolean sky){
        return sky||surface>light-size*.35;
    }
    public static float shadowRange(double distance){return (float)Math.max(0,Math.min(34,Double.isFinite(distance)?distance:34));}
    private GojoOpticsRules(){}
}
