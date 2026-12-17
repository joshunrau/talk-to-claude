package android.os; import java.util.*;
/** A clock the tests move by hand. */
public class Handler { public Handler(Looper l){}
  static class Job{long at,seq;Runnable r;} static long seq; public static long now=1000000; static final PriorityQueue<Job> q=new PriorityQueue<>((a,b)->a.at!=b.at?Long.compare(a.at,b.at):Long.compare(a.seq,b.seq));
  public boolean postDelayed(Runnable r,long d){Job j=new Job();j.at=now+d;j.seq=seq++;j.r=r;q.add(j);return true;}
  public boolean post(Runnable r){return postDelayed(r,0);} public void removeCallbacks(Runnable r){q.removeIf(j->j.r==r);}
  public static void run(long ms){long end=now+ms;while(!q.isEmpty()&&q.peek().at<=end){Job j=q.poll();now=Math.max(now,j.at);j.r.run();}now=end;} public static void clear(){q.clear();} }
