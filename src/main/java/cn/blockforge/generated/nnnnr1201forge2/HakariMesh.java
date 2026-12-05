package cn.blockforge.generated.nnnnr1201forge2;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;

/** Local-space geometry for the Private Pure Love Railway props and afterimages. */
final class HakariMesh {
    record Frame(Vec3 at, Vec3 right, Vec3 up, Vec3 fwd) {
        Frame(Vec3 at, Vec3 dir) { this(at, side(dir), new Vec3(0, 1, 0), dir); }
        Vec3 p(double x, double y, double z) { return at.add(right.scale(x)).add(up.scale(y)).add(fwd.scale(z)); }
    }

    private final BufferBuilder b;
    private final PoseStack ps;
    private final Vec3 camera;

    HakariMesh(BufferBuilder b, PoseStack ps, Vec3 camera) { this.b = b; this.ps = ps; this.camera = camera; }

    static Vec3 heading(Vec3 dir) {
        Vec3 d = dir.multiply(1, 0, 1).normalize();
        return d.lengthSqr() < .1 ? new Vec3(0, 0, 1) : d;
    }

    static Vec3 side(Vec3 dir) { return new Vec3(dir.z, 0, -dir.x).normalize(); }
    static int col(int rgb, double alpha) { return (Math.max(0, Math.min(255, (int) alpha)) << 24) | rgb; }

    void quad(Vec3 a, Vec3 c, Vec3 d, Vec3 e, int color) {
        vertex(a, color); vertex(c, color); vertex(d, color); vertex(e, color);
    }

    private void vertex(Vec3 v, int c) {
        b.vertex(ps.last().pose(), (float) v.x, (float) v.y, (float) v.z)
            .color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex();
    }

    void face(Frame f, double l, double y0, double r, double y1, double z, int c) {
        quad(f.p(l, y0, z), f.p(r, y0, z), f.p(r, y1, z), f.p(l, y1, z), c);
    }

    void box(Frame f, double l, double y0, double z0, double r, double y1, double z1,
             int front, int side, int top) {
        face(f, l, y0, r, y1, z0, front);
        face(f, l, y0, r, y1, z1, front);
        quad(f.p(l, y0, z0), f.p(l, y1, z0), f.p(l, y1, z1), f.p(l, y0, z1), side);
        quad(f.p(r, y0, z0), f.p(r, y0, z1), f.p(r, y1, z1), f.p(r, y1, z0), side);
        quad(f.p(l, y1, z0), f.p(r, y1, z0), f.p(r, y1, z1), f.p(l, y1, z1), top);
        quad(f.p(l, y0, z0), f.p(l, y0, z1), f.p(r, y0, z1), f.p(r, y0, z0), side);
    }

    void line(Vec3 start, Vec3 end, double width, int c) {
        if (start.distanceToSqr(end) > 1e-6) Client.ribbon(b, ps, start, end, width, c, camera);
    }

    void planeLine(Frame f, double x, double y, double endX, double endY, double z, double w, int c) {
        double dx = endX - x, dy = endY - y;
        double length = Math.sqrt(dx * dx + dy * dy);
        if (length < 1e-5) return;
        double nx = -dy / length * w, ny = dx / length * w;
        quad(f.p(x - nx, y - ny, z), f.p(endX - nx, endY - ny, z),
            f.p(endX + nx, endY + ny, z), f.p(x + nx, y + ny, z), c);
    }

    void ring(Vec3 at, double r, double w, int c) {
        if (r <= w) return;
        for (int i = 0; i < 44; i++) {
            double a = i * Math.PI / 22, an = (i + 1) * Math.PI / 22;
            Vec3 u = new Vec3(Math.cos(a), 0, Math.sin(a)), v = new Vec3(Math.cos(an), 0, Math.sin(an));
            quad(at.add(u.scale(r - w)), at.add(u.scale(r + w)), at.add(v.scale(r + w)), at.add(v.scale(r - w)), c);
        }
    }

    void door(Frame f, double w, double alpha, boolean cracked) {
        int metal = col(0x6a8695, alpha), edge = col(0x2a374c, alpha), shine = col(0xc9dce3, alpha);
        int rubber = col(0x1c2034, alpha), stripe = col(0xc23967, alpha);
        box(f, -w, 0, -.13, w, .17, .13, metal, edge, shine);
        box(f, -w, 2.74, -.13, w, 2.92, .13, metal, edge, shine);
        for (int side : new int[] {-1, 1}) {
            Frame panel = new Frame(f.p(side * w * .5, .13, 0), f.right, f.up, f.fwd);
            double h = w * .5;
            box(panel, -h + .035, 0, -.085, h - .035, 1.28, .085, metal, edge, shine);
            box(panel, -h + .035, 2.2, -.085, h - .035, 2.63, .085, metal, edge, shine);
            box(panel, -h + .035, 1.28, -.085, -h + .18, 2.2, .085, rubber, edge, shine);
            box(panel, h - .18, 1.28, -.085, h - .035, 2.2, .085, rubber, edge, shine);
            face(panel, -h + .18, 1.28, h - .18, 2.2, 0, col(0x6cd3ed, alpha * .33));
            for (double s : new double[] {-.10, .10}) {
                face(panel, -h + .06, .71, h - .06, .81, s, stripe);
                face(panel, -h + .06, .83, h - .06, .865, s, shine);
                face(panel, -h + .06, 2.43, h - .06, 2.57, s, rubber);
                for (int i = 0; i < 5; i++) {
                    double x = -h + .19 + i * (2 * h - .37) / 5;
                    face(panel, x, 2.473, x + .05, 2.53, s * 1.02, col(0xffcf71, alpha));
                }
                double handle = -side * (h - .20);
                face(panel, handle - .035, 1.07, handle + .035, 1.23, s, rubber);
                planeLine(panel, -.21, 1.36, .11, 2.12, s, .025, col(0xd9ffff, alpha * .55));
                if (cracked) cracks(panel, h - .20, s, alpha);
            }
        }
    }

    private void cracks(Frame f, double half, double z, double alpha) {
        int color = col(0xe5fdff, alpha);
        for (int i = 0; i < 9; i++) {
            double angle = i * 2 * Math.PI / 9, x = Math.cos(angle) * half, y = 1.78 + Math.sin(angle) * .39;
            double bendX = x * .48 + .035, bendY = 1.78 + (y - 1.78) * .52;
            planeLine(f, -.02, 1.78, bendX, bendY, z, .012, color);
            planeLine(f, bendX, bendY, x, y, z, .009, color);
            double next = angle + 2 * Math.PI / 9;
            planeLine(f, bendX, bendY, Math.cos(next) * half * .50 + .035,
                1.78 + Math.sin(next) * .20, z, .007, color);
        }
    }

    void train(Frame f, double half, double h, double length, boolean gold, double alpha) {
        double tail = -length, nose = length * .11;
        int under = col(gold ? 0x7f3613 : 0x493276, alpha), body = col(gold ? 0xff9e25 : 0x8657ea, alpha);
        int cap = col(gold ? 0xffd659 : 0x53fce5, alpha), tint = col(gold ? 0xc45b12 : 0x27318e, alpha);
        int edge = col(gold ? 0xffec95 : 0xff59bc, alpha * 1.25), light = col(0xfff7dc, alpha * 1.4);
        box(f, -half * .95, .09, tail, half * .95, h * .24, 0, under, under, tint);
        box(f, -half, h * .24, tail, half, h * .82, 0, body, body, cap);
        box(f, -.83 * half, h * .82, tail, .83 * half, h, 0, cap, body, cap);
        box(f, -.86 * half, h * .21, 0, .86 * half, h * .81, nose, body, tint, cap);
        face(f, -.68 * half, h * .48, .68 * half, h * .74, nose + .025, tint);
        face(f, -.46 * half, h * .76, .46 * half, h * .82, nose + .027, edge);
        face(f, -.48 * half, h * .19, .48 * half, h * .22, nose + .029, edge);
        for (int side : new int[] {-1, 1}) {
            double x = side * half;
            face(f, side * .60 * half - .13 * half, h * .31, side * .60 * half + .13 * half, h * .42, nose + .028, light);
            int windows = Math.max(2, (int) (length / 1.32));
            for (int i = 0; i < windows; i++) {
                double z = -(i + .13) * length / windows, z0 = z - .68 * length / windows;
                quad(f.p(x * 1.007, h * .49, z0), f.p(x * 1.007, h * .49, z),
                    f.p(x * 1.007, h * .73, z), f.p(x * 1.007, h * .73, z0), tint);
                line(f.p(x * 1.01, h * .74, z0), f.p(x * 1.01, h * .74, z), .028, edge);
            }
            line(f.p(x, h * .28, tail), f.p(x, h * .28, nose * .8), .045, edge);
            line(f.p(x * .82, h * .99, tail), f.p(x * .82, h * .99, .03), .035, cap);
        }
    }

    void coin(Frame f, double radius, double alpha) {
        int rim = col(0xc77619, alpha), gold = col(0xf7b93c, alpha), light = col(0xffe59a, alpha);
        for (int i = 0; i < 28; i++) {
            double a = i * Math.PI / 14, n = (i + 1) * Math.PI / 14;
            double x = Math.cos(a) * radius, y = Math.sin(a) * radius;
            double u = Math.cos(n) * radius, v = Math.sin(n) * radius;
            quad(f.p(x, y, -.09), f.p(u, v, -.09), f.p(u, v, .09), f.p(x, y, .09), i % 2 == 0 ? rim : gold);
            for (double z : new double[] {-.09, .09}) {
                quad(f.p(0, 0, z), f.p(x, y, z), f.p(u, v, z), f.p(0, 0, z), gold);
                planeLine(f, x * .83, y * .83, u * .83, v * .83, z * 1.02, .018, light);
            }
        }
        for (double z : new double[] {-.093, .093}) {
            planeLine(f, -.24, .29, .24, .29, z, .043, light);
            planeLine(f, .24, .29, -.12, -.33, z, .043, light);
        }
    }

    void slot(Frame f, double alpha, double reel, boolean gold) {
        int edge = col(gold ? 0xffcf55 : 0xff384e, alpha), body = col(0x36122d, alpha);
        box(f, -.83, 0, -.18, .83, 1.20, .18, body, edge, edge);
        box(f, .77, .42, -.08, 1.04, .55, .08, edge, body, edge);
        box(f, .99, .54, -.063, 1.07, .95, .063, edge, body, edge);
        box(f, .94, .93, -.09, 1.14, 1.08, .09, edge, body, edge);
        for (int i = 0; i < 3; i++) {
            double x = (i - 1) * .51;
            face(f, x - .22, .31, x + .22, .90, .183, col(0x110e1e, alpha));
            int r = gold && reel >= 16 ? 0 : ((int) (reel * .85 + i * 1.7) & 3);
            double y = .61 + (gold && reel >= 16 ? 0 : Math.sin(reel * 1.6 + i) * .1);
            if (r == 0) {
                planeLine(f, x - .12, y + .15, x + .12, y + .15, .191, .023, edge);
                planeLine(f, x + .12, y + .15, x - .06, y - .16, .191, .023, edge);
            } else if (r == 1) {
                planeLine(f, x - .14, y, x + .14, y, .191, .033, edge);
            } else {
                planeLine(f, x - .14, y, x + .13, y, .191, .026, edge);
                planeLine(f, x, y + .16, x, y - .16, .191, .026, edge);
            }
        }
        face(f, -.62, .08, .62, .18, .189, edge);
    }

    void card(Frame f, double alpha, double split) {
        int border = col(0xffc14f, alpha), inset = col(0x7c461b, alpha), pips = col(0xffe6a5, alpha);
        for (int side : new int[] {-1, 1}) {
            Frame piece = new Frame(f.p(side * split, -split * .22, side * split * .08), f.right, f.up, f.fwd);
            double left = side < 0 ? -.79 : 0, right = side < 0 ? 0 : .79;
            box(piece, left, -.98, -.06, right, .98, .06, border, inset, pips);
            for (double z : new double[] {-.064, .064}) {
                face(piece, left + .035, -.90, right - .035, .90, z, inset);
                quad(piece.p(0, .61, z * 1.04), piece.p(right + left - side * .27, 0, z * 1.04),
                    piece.p(0, -.61, z * 1.04), piece.p(0, 0, z * 1.04), pips);
            }
        }
    }

    void ghost(Frame f, double scale, int light, int dark, double reach) {
        double s = scale;
        box(f, -.27*s, .73*s, -.14*s, .27*s, 1.40*s, .14*s, light, dark, light);
        box(f, -.20*s, 1.40*s, -.20*s, .20*s, 1.85*s, .20*s, light, dark, light);
        for (int side : new int[] {-1, 1}) {
            double x = side * .15 * s;
            box(f, x-.11*s, .04*s, -.11*s, x+.11*s, .76*s, .11*s, light, dark, light);
            x = side * .37 * s;
            box(f, x-.10*s, (reach > 0 ? 1.17 : .69)*s, -.10*s, x+.10*s, 1.40*s,
                (.10 + (side > 0 ? reach : reach * .45))*s, light, dark, light);
        }
    }

    void octa(Vec3 c, double r, double angle, int light, int dark, int reflect) {
        Vec3 x = new Vec3(Math.cos(angle), .23 * Math.sin(angle * 1.4), Math.sin(angle)).normalize().scale(r);
        Vec3 y = new Vec3(-x.z, x.x * .4, x.x).normalize().scale(r);
        Vec3 z = x.cross(y).normalize().scale(r);
        Vec3 a = c.add(x), d = c.add(y), e = c.subtract(x), f = c.subtract(y);
        Vec3 high = c.add(z), low = c.subtract(z);
        quad(high, a, d, d, light); quad(high, d, e, e, reflect); quad(high, e, f, f, dark); quad(high, f, a, a, light);
        quad(low, a, d, d, dark); quad(low, d, e, e, light); quad(low, e, f, f, reflect); quad(low, f, a, a, dark);
    }
}
