package dev.pgs;
public class CooldownTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
 check(CooldownState.duration(10)==420000);check(CooldownState.duration(1350)==7200000);check(CooldownState.duration(10000)==7200000);check(CooldownState.duration(0)==0);
 check(CooldownState.distance(0,179.99,0,-179.99)<3);
 CooldownState s=new CooldownState();long now=100000000;check(s.remaining(now,45,45)==0);
 check(s.displayRemaining(now,true,45,45)==-1);check(s.displayRemaining(now,false,45,45)==-1);
 s.add(new CooldownState.Entry(1,now,0,0,"Ball throw"));
 check(s.displayRemaining(now,false,45,45)==-1);check(s.displayRemaining(now,true,Double.NaN,45)==-1);
 check(s.displayRemaining(now,true,0,0)==0);check(s.displayRemaining(now,true,45,45)==7200000);
 for(boolean dark:new boolean[]{false,true}){
     int unknown=CooldownState.displayColor(-1,0,dark),zero=CooldownState.displayColor(0,0,dark);
     check(unknown!=zero);
     java.util.Set<Integer> waiting=new java.util.HashSet<>();
     for(int color=0;color<4;color++){
         int wait=CooldownState.displayColor(1000,color,dark);check(wait!=unknown&&wait!=zero&&waiting.add(wait));
         check(CooldownState.displayColor(-1,color,dark)==unknown&&CooldownState.displayColor(0,color,dark)==zero);
     }
     check(CooldownState.displayColor(1000,99,dark)==CooldownState.displayColor(1000,0,dark));
 }
 check(s.remaining(now,0,0)==0);check(s.remaining(now,45,45)==7200000);check(s.remaining(now+3600000,45,45)==3600000);
 s.add(new CooldownState.Entry(2,now+1000,45,45,"Spin"));check(s.remaining(now+1000,45,45)==7199000);
 CooldownState restored=new CooldownState();restored.decode(s.encode());check(restored.rows.size()==2);check(restored.remaining(now+1000,45,45)==7199000);check(restored.remaining(now+7200000,45,45)==0);
 check(restored.remaining(now-1000,45,45)<=7200000);restored.decode("corrupt\n"+s.encode());check(restored.rows.size()==2);
 System.out.println("PASS cooldown distance chart, dateline, elapsed time, previous-location anchor, persistence, corrupt rows, clock rollback");
 }
}
