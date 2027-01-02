package terramines.client;

public final class TreadMotionTest {
  private static void check(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  public static void main(String[] args) {
    TreadMotion m = new TreadMotion();
    m.sample(true,0,0,false);
    check(m.volume()==0 && m.scrubVolume()==0,"stationary");
    m.sample(true,.05f,0,false);
    float slow = m.pitch();
    for (int i=0;i<4;i++) m.sample(true,.1f,0,false);
    check(m.pitch()>slow && m.scrubVolume()==0,"straight travel");
    float normal = m.pitch();
    for (int i=0;i<12;i++) m.sample(true,i%4==0 ? .4f : 0,0,false);
    check(Math.abs(m.pitch()-normal)<.001 && m.volume()>0,"batched position updates");
    for (int i=0;i<6;i++) m.sample(true,0,0,true);
    check(m.volume()>0,"continuous recall");
    for (int i=0;i<4;i++) m.sample(true,0,0,false);
    check(m.volume()==0,"stop");
    m.sample(true,0,2.5f,false);
    check(m.volume()>0 && m.scrubVolume()>0,"pivot in place");
    m.sample(false,0,0,false);
    check(m.volume()==0 && m.scrubVolume()==0,"block contact or power loss");
    m.sample(true,.15f,0,false);
    check(m.pitch()>normal && m.scrubVolume()==0,"no residual scrub");
    check(!m.reversing(),"forward travel");
    m.sample(true,-.1f,0,false);
    check(m.reversing() && m.volume()>0,"manual reverse");
    for (int i=0;i<3;i++) m.sample(true,0,0,false);
    check(m.reversing(),"preserve cadence between packets");
    m.sample(true,0,0,false);
    check(!m.reversing(),"stopped");
    m.sample(true,-.1f,2.5f,true);
    check(m.reversing(),"reverse curve on recall");
    m.sample(true,0,2.5f,true);
    check(!m.reversing(),"pivot");
    m.sample(true,-.05f,0,true);
    check(m.reversing(),"automatic return");
    m.sample(true,.05f,0,true);
    check(!m.reversing(),"retracing a reverse segment");
    m.sample(true,-.1f,0,false);
    m.sample(false,0,0,false);
    check(!m.reversing(),"shutdown");
    System.out.println("Tread motion and backup tests passed");
  }
}
