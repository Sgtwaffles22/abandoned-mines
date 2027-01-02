package terramines.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import terramines.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Articulated fittings, in dock or crawler coordinates. All dimensions are in blocks. */
final class IndustrialRig {
  private static final int IRON=0xff5a606a, DARK=0xff23232d, CHROME=0xffdce5eb,
      BLACK=0xff15141a, AMBER=0xffffae17, BRASS=0xffce7538, HOT=0xffffed87,
      YELLOW=0xffe1960b, TEAL=0xff47edc2;
  private static final RenderType METAL=RenderType.entityCutoutNoCull(
      ResourceLocation.withDefaultNamespace("textures/block/iron_block.png"));
  private static final RenderType GANTRY=RenderType.entityCutoutNoCull(
      ResourceLocation.parse("terra_mines:xl8/gantry.png"));
  private static final int[] SIDES={-1,1};
  // Corner bits are X, Y and Z. The last three values are the face normal.
  private static final int[][] FACES={{0,4,6,2,-1,0,0},{5,1,3,7,1,0,0},
      {0,1,5,4,0,-1,0},{6,7,3,2,0,1,0},{1,0,2,3,0,0,-1},{4,5,7,6,0,0,1}};
  private final PoseStack pose;
  private final VertexConsumer v;
  private final int light;
  private IndustrialRig(PoseStack pose,MultiBufferSource buffers,int light) {
    this.pose=pose;
    this.light=light;
    v=buffers.getBuffer(METAL);
  }
  private void box(int color,double x,double y,double z,double w,double h,double d) {
    cuboid(v,color,x,y,z,w,h,d,null);
  }
  private record Panel(float u,float v,float width,float height) {}
  private static final Panel BEAM=new Panel(0,0,80,14), GUARD=new Panel(0,16,14,14),
      END=new Panel(16,16,6,14), PLAIN=new Panel(30,17,4,4);
  private void cuboid(VertexConsumer out,int color,double x,double y,double z,double w,double h,double d,Panel paint) {
    var p=pose.last();
    int brightness=color==HOT || color==TEAL?LightTexture.FULL_BRIGHT:light;
    for(int[] face:FACES) {
      Panel uv=paint;
      if(paint==BEAM && face[6]!=1 || paint==GUARD && face[5]!=0) uv=PLAIN;
      else if(paint==GUARD && face[6]!=0) uv=END;
      for(int i=0;i<4;i++) {
        int b=face[i];
        float u=i==0 || i==3?0:1, t=i<2?1:0;
        if(uv!=null) {
          u=(uv.u+u*uv.width)/80;
          t=(uv.v+t*uv.height)/32;
        }
        out.addVertex(p,(float)(x+((b&1)-.5)*w),(float)(y+(((b>>1)&1)-.5)*h),(float)(z+((b>>2)-.5)*d))
            .setColor(color).setUv(u,t).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(brightness).setNormal(p,face[4],face[5],face[6]);
      }
    }
  }
  private void link(int color,Vec3 a,Vec3 b,double w) {
    var delta=b.subtract(a);
    double length=delta.length();
    if(length<.001)return;
    var direction=delta.scale(1/length);
    pose.pushPose();
    pose.translate(a.x,a.y,a.z);
    pose.mulPose(new Quaternionf().rotationTo(0,1,0,(float)direction.x,(float)direction.y,(float)direction.z));
    box(color,0,length*.5,0,w,length+.012,w);
    pose.popPose();
  }
  private void cylinder(Vec3 a,Vec3 b,int color,double w) {
    link(CHROME,a,b,w*.55);
    link(color,a,a.lerp(b,.55),w);
    link(DARK,a.lerp(b,.49),a.lerp(b,.6),w*1.1);
    box(IRON,b.x,b.y,b.z,w,w,w);
  }
  // Station coordinates use sixteenths, with the chart on the north face.
  static void scanner(PoseStack pose,MultiBufferSource buffers,GeologicalStation.Scanner be,int light,float angle) {
    var g=new IndustrialRig(pose,buffers,light);
    boolean powered=be.getSpeed()!=0, surveying=powered && be.scanning();
    pose.pushPose();
    pose.scale(1/16f,1/16f,1/16f);
    pose.pushPose();
    pose.mulPose(Axis.YP.rotation(angle));
    g.box(DARK,0,13.65,0,4.96,3.7,4.96);
    for(int i=0;i<3;i++) g.box(BRASS,0,12.31+i*1.2,0,6.66,.63,6.66);
    g.box(IRON,0,15.57,0,5.75,.35,5.75);
    g.box(surveying?TEAL:powered?HOT:DARK,0,15.86,0,2.27,.23,2.27);
    // The brass counterweight and pickup make the rotation readable from above.
    g.box(YELLOW,0,15.86,2,1.25,.22,1.59);
    g.box(BLACK,0,15.86,-2,2.2,.22,.85);
    g.box(YELLOW,0,13.55,3.28,1.2,3.43,.43);
    pose.popPose();
    if(powered) {
      double sweep=Math.sin(angle)*3.45;
      for(int i=0;i<8;i++) {
        double x=i-3.5;
        double height=surveying?1.45+Math.sin(angle+i*1.75)*1.13:.32;
        g.box(surveying && Math.abs(x-sweep)<.8?HOT:TEAL,x,7.75,-6.65,.79,height,.16);
      }
      if(surveying) g.box(TEAL,sweep,7.75,-6.79,.24,4.12,.08);
    }
    pose.popPose();
  }

  static void dock(PoseStack pose,MultiBufferSource buffers,CrawlerMotor be,int light,float t) {
    var g=new IndustrialRig(pose,buffers,light);
    var service=be.service();
    float reach=service.arms(t);
    if(be.gantry()) g.gantry(be,reach,t);
    if(be.unloadingDock()) {
      // The crawler sleeve travels one block back. Meet it halfway across the two-block gap.
      double slide=.75*be.sleeve(t);
      g.box(BLACK,2,2.5,-.48+slide*.5,.54,.54,.12+slide);
      g.box(IRON,2,2.5,-.41+slide,.77,.77,.14);
      g.box(AMBER,2,2.5,-.32+slide,.66,.66,.05);
      g.box(DARK,2,2.5,-.28+slide,.55,.55,.04);
      if(slide>.71) {
        double pulse=(be.getLevel().getGameTime()%6+t)/6.;
        g.box(HOT,2,2.5,.19-pulse*.61,.57,.57,.1);
      }
    }
    for(int i=0;i<4;i++) {
      double y=.64+.39*i;
      g.box(IRON,4.24,y,-.54,.36,.37,.94);
      g.box(BLACK,4.43,y,-.54,.04,.29,.82);
      g.box(BRASS,4.46,y,-.54,.035,.055,.33);
      g.box(service.count(i)>0?HOT:DARK,4.46,y,-.85,.04,.1,.08);
    }
    // Finish all metal work before changing the shared vertex buffer.
    if(be.gantry()) g.paintedFrame(buffers.getBuffer(GANTRY));
  }

  private static final double FRONT_Z=8.94, REAR_Z=1.17;
  private static double postX(int side,boolean front) { return 2+side*(front?2.33:2.25); }

  // The beam and structural guards use their own UVs. There are no stripe
  // meshes or coplanar decals on top of the painted steel.
  private void paintedFrame(VertexConsumer out) {
    cuboid(out,-1,2,5.47,9.10,4.94,.84,.42,BEAM);
    for(int side:SIDES) {
      cuboid(out,-1,postX(side,true),1.42,FRONT_Z,.31,.88,.785,GUARD);
      cuboid(out,-1,postX(side,false),1.42,REAR_Z,.45,.88,.92,GUARD);
    }
  }

  private void leg(int side,boolean front) {
    double x=postX(side,front), z=front?FRONT_Z:REAR_Z;
    // The front shoes sit at the very edge of the five-block berth.
    double w=front?.32:.46, d=front?.80:.96;
    box(BLACK,x,.12,z,w+.01,.24,d+.29);
    box(IRON,x,.48,z,w-.03,.49,d+.03);
    box(DARK,x,3.44,z,w-.09,3.16,d-.19);
    box(YELLOW,x,3.4,z,w-.055,3.08,d-.35);
    for(int end:SIDES) box(IRON,x,3.44,z+end*(d/2-.09),w-.04,3.16,.095);
    for(double y:new double[]{.81,3.16,4.91}) {
      box(DARK,x,y,z,w,.36,d);
      box(CHROME,x+side*(w/2+.005),y,z,.018,.17,.17);
    }
    box(IRON,x,1.9,z,w,.09,d+.015);
    if(front) {
      // Short upper knees support the nose without crowding the cutter.
      link(YELLOW,new Vec3(x,3.96,z-.28),new Vec3(x,5.1,z-1.53),.2);
      box(DARK,x,3.98,z-.28,.31,.26,.37);
      box(IRON,x,5.05,z-1.53,.32,.31,.37);
      return;
    }
    var heel=new Vec3(x,3.16,1.59);
    var head=new Vec3(x,5.1,4.12);
    cylinder(heel,head,YELLOW,.28);
    for(var pin:new Vec3[]{heel,head}) {
      box(DARK,x,pin.y,pin.z,.41,.4,.4);
      box(BRASS,x+side*.21,pin.y,pin.z,.04,.24,.24);
      box(CHROME,x+side*.235,pin.y,pin.z,.016,.12,.12);
    }
  }

  private void truss(int side) {
    double x=postX(side,false);
    // Heavy lower flange and a separate upper channel around an open lattice.
    box(DARK,x,5.15,5.04,.44,.29,8.9);
    box(IRON,x,5.03,5.04,.46,.095,8.93);
    box(YELLOW,x,5.81,5.04,.43,.21,8.88);
    box(BLACK,x,5.94,5.04,.45,.065,8.91);
    for(int i=0;i<8;i++) {
      double z=.97+i*1.025;
      link(AMBER,new Vec3(x,i%2==0?5.25:5.77,z),new Vec3(x,i%2==0?5.77:5.25,z+1.025),.15);
    }
    for(int i=0;i<5;i++) {
      double z=.97+i*2.05;
      box(IRON,x,5.52,z,.38,.53,.15);
      box(DARK,x+side*.21,5.53,z,.05,.7,.29);
      for(double y:new double[]{5.31,5.76}) box(CHROME,x+side*.24,y,z,.017,.085,.085);
    }
  }

  // Split trolley runs either side of the fixed overhead charging shoe.
  private void carriage(int side,double travel,float reach) {
    double x=2+side*1.66;
    box(CHROME,x,5.12,4.92,.13,.13,8.15);
    box(BLACK,x,4.97,travel,.55,.34,.79);
    box(AMBER,x,4.91,travel,.58,.18,.67);
    box(DARK,2+side*1.1,4.95,travel,1.12,.24,.47);
    box(YELLOW,2+side*1.1,4.79,travel,1.07,.1,.42);
    var pivot=new Vec3(2+side*1.5,4.78,travel);
    var elbow=new Vec3(2+side*1.94,4.56-reach*1.32,travel-.19);
    var wrist=new Vec3(2+side*1.25,4.39-reach*2.24,travel);
    cylinder(pivot,elbow,YELLOW,.22);
    box(DARK,elbow.x,elbow.y,elbow.z,.32,.32,.34);
    box(BRASS,elbow.x+side*.17,elbow.y,elbow.z,.05,.18,.18);
    cylinder(elbow,wrist,IRON,.16);
    box(reach>.94?HOT:BRASS,wrist.x,wrist.y,wrist.z,.17,.28,.18);
  }

  private void header(CrawlerMotor m) {
    int lamp=m.getSpeed()!=0?HOT:IRON;
    box(IRON,2,5.05,9.25,4.82,.09,.4);
    for(int side:SIDES) {
      double x=2+side*2.17;
      box(YELLOW,x,5.5,9.32,.59,.9,.41);
      box(DARK,x,5.43,9.53,.48,.49,.09);
      box(lamp,x,5.43,9.59,.34,.31,.065);
      box(BLACK,x,5.43,9.63,.36,.035,.025);
      box(m.service().busy()?HOT:m.charging()?TEAL:IRON,x,5.8,9.54,.35,.087,.06);
    }
    // A five-cell battery outline reads from the approach, even at night.
    box(IRON,2,5.47,9.48,1.64,.57,.07);
    box(IRON,2.86,5.47,9.48,.092,.25,.06);
    box(BLACK,2,5.47,9.52,1.52,.45,.035);
    int charge=m.hasBattery()?m.batteryPercent():0;
    for(int i=0;i<5;i++) {
      double x=2+(i-2)*.292;
      box(charge>20*i?TEAL:DARK,x,5.47,9.55,.235,.34,.045);
    }
  }

  private void gantry(CrawlerMotor m,float reach,float partial) {
    double travel=m.service().travel(reach);
    for(int side:SIDES) {
      leg(side,false);
      leg(side,true);
      truss(side);
      carriage(side,travel,reach);
    }
    // The painted header is the fifth crossmember. Stop the lamp rails
    // behind it so they never break through the stripe texture.
    for(int i=0;i<4;i++) {
      double z=.97+2.05*i;
      box(IRON,2,5.44,z,4.09,.22,.36);
      for(int side:SIDES) {
        box(BLACK,2+side*.93,5.27,z,1.03,.12,.31);
        box(m.getSpeed()!=0?HOT:IRON,2+side*.93,5.19,z,.94,.056,.19);
      }
      double mid=z+1.025;
      box(DARK,2,5.66,mid,4.13,.22,2.04);
      for(int side:SIDES) {
        double x=2+side*1.08;
        box(IRON,x,5.81,mid,1.7,.08,1.84);
        for(int k=-1;k<=1;k++) box(BLACK,x,5.88,mid+k*.32,1.14,.06,.15);
      }
    }
    box(YELLOW,2,5.86,5.04,.32,.18,8.21);
    pose.pushPose();
    pose.translate(0,0,-.16);
    header(m);
    pose.popPose();
    double drop=m.chargeArm(partial)*1.15;
    box(DARK,2,5.3,3.53,.98,.53,.8);
    box(YELLOW,2,4.87,3.53,.81,.36,.66);
    box(BLACK,2,4.45-drop/2,3.53,.31,.58+drop,.36);
    for(int side:SIDES) box(CHROME,2+side*.32,4.45-drop/2,3.53,.105,.58+drop,.105);
    box(DARK,2,4.15-drop,3.53,1.02,.23,.59);
    box(m.charging()?TEAL:BRASS,2,4.13-drop,3.53,1.04,.09,.61);
  }

  static void body(PoseStack pose,MultiBufferSource buffers,CrawlerMotor be,int light,float t) {
    var g=new IndustrialRig(pose,buffers,light);
    var service=be.service();
    int paint=service.color()==-1?AMBER:service.color()|0xff000000;
    boolean powered=be.driveSpeed()!=0 && !be.paused();
    float time=be.getLevel().getGameTime()%3600+t;
    for(int side:SIDES) {
      g.suspension(be,t,side,paint);
      g.hose(be,t,side);
      g.panels(side,paint,service.stripes());
      g.fan(-1.17+side*.40,be.fanAngle(t)*side);
    }
    if(powered && !be.parked()) {
      pose.pushPose();
      pose.translate(0,3.665,1.915);
      pose.mulPose(Axis.YP.rotationDegrees(time*18));
      g.box(HOT,0,0,.24,.14,.19,.065);
      g.box(BRASS,0,0,-.24,.14,.19,.065);
      pose.popPose();
    }
    // Font rendering may flush the metal buffer. Always emit lettering last.
    var font=Minecraft.getInstance().font;
    String id=service.company().isBlank()?"XL8  "+service.number():service.company()+"  "+service.number();
    float scale=Math.min(.025f,1.46f/Math.max(1,font.width(id)));
    for(int side:SIDES) {
      pose.pushPose();
      pose.translate(side*2.034,1.87,-1.34);
      pose.mulPose(Axis.YP.rotationDegrees(side*90));
      pose.scale(scale,-scale,scale);
      font.drawInBatch(id,-font.width(id)/2f,-4,0xffffe8ac,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,light);
      pose.popPose();
    }
  }

  private void suspension(CrawlerMotor be,float t,int side,int paint) {
    double angle=Math.toRadians(be.trackAngle(side>0,t));
    double offset=be.trackOffset(side>0,t);
    for(double z:new double[]{-2.68,-.32,1.43}) {
      var axle=new Vec3(2.04*side,offset+.57*Math.cos(angle)+z*Math.sin(angle),z*Math.cos(angle)-.57*Math.sin(angle));
      var cap=new Vec3(2.04*side,1.4,z-.19);
      box(DARK,cap.x,cap.y,cap.z,.22,.19,.26);
      cylinder(cap,axle,paint,.14);
      box(BRASS,side*2.13,axle.y,axle.z,.065,.11,.11);
    }
  }
  private void hose(CrawlerMotor be,float t,int side) {
    Vec3 start=new Vec3(1.32*side,2.72,1.26);
    Vec3 end=new Vec3(1.28*side,2.31+be.lift(t),2.36+be.feed(t));
    Vec3 prev=start;
    for(int i=1;i<=9;i++) {
      double u=i/9.,bow=4*u*(1-u);
      Vec3 point=start.lerp(end,u).add(side*.5*bow,.32*bow,0);
      link(i==1 || i==9?BRASS:BLACK,prev,point,i==1 || i==9?.14:.093);
      prev=point;
    }
  }
  private void panels(int side,int paint,int stripes) {
    box(paint,side*1.965,1.85,-1.34,.093,.81,1.73);
    box(DARK,side*2.018,1.87,-1.34,.026,.36,1.59);
    box(paint,side*1.912,1.74,-3.08,.071,.52,.78);
    box(paint,side*1.729,1.89,1.13,.085,.81,1.41);
    for(int i=0;i<6;i++) box(IRON,side*1.783,1.91,.61+i*.2,.043,.48,.075);
    if(stripes==0)return;
    box(stripes==1?BLACK:paint,side*2.009,1.254,-.83,.015,.33,6.06);
    if(stripes==1) for(int i=0;i<17;i++) {
      pose.pushPose();
      pose.translate(side*2.022,1.254,-3.66+i*.35);
      pose.mulPose(Axis.XP.rotationDegrees(29*side));
      box(CHROME,0,0,0,.013,.275,.159);
      pose.popPose();
    }
  }
  private void fan(double z,float angle) {
    box(IRON,0,2.924,z,.77,.09,.76);
    box(BLACK,0,2.981,z,.68,.032,.68);
    pose.pushPose();
    pose.translate(0,3.014,z);
    pose.mulPose(Axis.YP.rotationDegrees(angle));
    for(int i=0;i<5;i++) {
      pose.mulPose(Axis.YP.rotationDegrees(72));
      box(CHROME,.185,0,0,.24,.026,.085);
    }
    box(BRASS,0,0,0,.16,.066,.16);
    pose.popPose();
    for(int i=-2;i<=2;i++)box(DARK,i*.145,3.066,z,.029,.033,.74);
  }
}
