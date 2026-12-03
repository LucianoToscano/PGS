package dev.pgs;

import android.os.SystemClock;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Real controllers; deterministic concurrent preflight, no game or Android runtime. */
public final class BattleSessionGateTest {
    private static void check(boolean ok,String message) {
        if(!ok)throw new AssertionError(message);
    }
    private static void reset() {
        AutoRaid.reset();
        AutoMax.reset();
        Control.engine=new MotionEngine();
        Control.ready=true;
        Control.battle=1;
        Control.gameRoute=false;
        Control.planning=false;
        Control.saves=Control.events=0;
        Control.preflight=null;
        SystemClock.now=100000;
    }
    private static void race(boolean same) throws Exception {
        reset();
        Control.preflight=new CyclicBarrier(2);
        AtomicInteger success=new AtomicInteger(), refused=new AtomicInteger();
        AtomicReference<Throwable> failure=new AtomicReference<>();
        java.util.function.Consumer<Runnable> enter=action->{
            try { action.run();success.incrementAndGet(); }
            catch(IllegalStateException expected) {
                if(expected.getMessage().contains("current automation")||
                   expected.getMessage().contains("before changing its settings"))refused.incrementAndGet();
                else failure.compareAndSet(null,expected);
            } catch(Throwable t){failure.compareAndSet(null,t);}
        };
        Thread raid=new Thread(()->enter.accept(()->AutoRaid.start(new AutoRaidPreferences())));
        Thread max=new Thread(()->enter.accept(()->{
            if(same)AutoRaid.start(new AutoRaidPreferences());else AutoMax.start(new AutoMaxPreferences());
        }));
        raid.setDaemon(true);max.setDaemon(true);
        raid.start();max.start();raid.join(5000);max.join(5000);
        Control.preflight=null;
        check(!raid.isAlive()&&!max.isAlive(),"admission deadlocked");
        if(failure.get()!=null)throw new AssertionError("unexpected refusal",failure.get());
        check(success.get()==1&&refused.get()==1,"exactly one concurrent start must win");
        check(AutoRaid.running()!=AutoMax.running(),"exactly one active session");
        check(Control.saves==1&&Control.events==1,"loser persisted or emitted");
        if(AutoRaid.running()){
            AutoRaid.stop();
            try{AutoMax.start(new AutoMaxPreferences());throw new AssertionError("Max starts during Raid stop");}
            catch(IllegalStateException expected){check(expected.getMessage().contains("current automation"),"wrong stop guard");}
            AutoRaid.reset();
            AutoMax.start(new AutoMaxPreferences());
            check(AutoMax.running(),"Max can start after Raid reset");
        }else{
            AutoMax.stop();
            try{AutoRaid.start(new AutoRaidPreferences());throw new AssertionError("Raid starts during Max stop");}
            catch(IllegalStateException expected){check(expected.getMessage().contains("current automation"),"wrong stop guard");}
            AutoMax.reset();
            AutoRaid.start(new AutoRaidPreferences());
            check(AutoRaid.running(),"Raid can start after Max reset");
        }
    }
    public static void main(String[] args)throws Exception{
        for(int i=0;i<50;i++)race(false);
        for(int i=0;i<20;i++)race(true);
        reset();
        System.out.println("PASS BattleSessionGate: 70 concurrent starts and stopping/reset checks");
    }
}
