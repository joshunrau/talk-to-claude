import java.io.*; import java.util.*; import java.util.zip.*; import org.objectweb.asm.*;
/** Adds a few newer method signatures to Ubuntu's Android 6 android.jar so javac can see them. Compile-time only; nothing here is shipped. */
public class Stubs {
  static final int P=Opcodes.ACC_PUBLIC, A=Opcodes.ACC_ABSTRACT, S=Opcodes.ACC_STATIC, F=Opcodes.ACC_FINAL;
  static Map<String,List<String[]>> add=new TreeMap<>(); static Map<String,String[]> create=new LinkedHashMap<>();
  static void m(String c,String n,String d){ add.computeIfAbsent(c,k->new ArrayList<>()).add(new String[]{n,d}); }
  static void c(String n,String sup,String flags){ create.put(n,new String[]{sup,flags}); }
  static void body(MethodVisitor v,String n,String d,String sup){ v.visitCode(); if(n.equals("<init>")){v.visitVarInsn(Opcodes.ALOAD,0);v.visitMethodInsn(Opcodes.INVOKESPECIAL,sup,"<init>","()V",false);}
    v.visitTypeInsn(Opcodes.NEW,"java/lang/RuntimeException");v.visitInsn(Opcodes.DUP);v.visitMethodInsn(Opcodes.INVOKESPECIAL,"java/lang/RuntimeException","<init>","()V",false);v.visitInsn(Opcodes.ATHROW);v.visitMaxs(3,10);v.visitEnd(); }
  /** javac finds a nested class through its outer class, so the outer one has to list it. */
  static void inner(ClassWriter w,String outer){ for(Map.Entry<String,String[]> e:create.entrySet()) if(e.getKey().startsWith(outer+"$")&&e.getKey().lastIndexOf('$')==outer.length())
    w.visitInnerClass(e.getKey(),outer,e.getKey().substring(outer.length()+1),P|S|(e.getValue()[1].equals("abstract")?A:0)); }
  public static void main(String[] a) throws Exception {
    String ks="android/app/KeyguardManager$KeyguardDismissCallback", gd="android/accessibilityservice/GestureDescription", gcb="android/accessibilityservice/AccessibilityService$GestureResultCallback";
    m("android/accessibilityservice/AccessibilityService","dispatchGesture","(L"+gd+";L"+gcb+";Landroid/os/Handler;)Z");
    m("android/accessibilityservice/AccessibilityService","setCacheEnabled","(Z)Z");
    m("android/app/KeyguardManager","requestDismissKeyguard","(Landroid/app/Activity;L"+ks+";)V");
    String ci="android/media/session/MediaSessionManager$RemoteUserInfo"; c(ci,"java/lang/Object",""); m(ci,"getPackageName","()Ljava/lang/String;"); m("android/media/session/MediaSession","getCurrentControllerInfo","()L"+ci+";");
    m("android/app/Activity","setShowWhenLocked","(Z)V"); m("android/app/Activity","setTurnScreenOn","(Z)V");
    String am="android/media/AudioManager"; m(am,"getActiveRecordingConfigurations","()Ljava/util/List;"); m(am,"getActivePlaybackConfigurations","()Ljava/util/List;");
    String cb=am+"$AudioPlaybackCallback"; c(cb,"java/lang/Object","abstract"); m(cb,"<init>","()V"); m(cb,"onPlaybackConfigChanged","(Ljava/util/List;)V"); m(am,"registerAudioPlaybackCallback","(L"+cb+";Landroid/os/Handler;)V");
    m(am,"requestAudioFocus","(Landroid/media/AudioFocusRequest;)I"); m(am,"abandonAudioFocusRequest","(Landroid/media/AudioFocusRequest;)I");
    c(gd,"java/lang/Object",""); c(gd+"$Builder","java/lang/Object",""); m(gd+"$Builder","<init>","()V"); m(gd+"$Builder","addStroke","(L"+gd+"$StrokeDescription;)L"+gd+"$Builder;"); m(gd+"$Builder","build","()L"+gd+";");
    c(gd+"$StrokeDescription","java/lang/Object",""); m(gd+"$StrokeDescription","<init>","(Landroid/graphics/Path;JJ)V");
    c(gcb,"java/lang/Object","abstract"); m(gcb,"<init>","()V");
    c(ks,"java/lang/Object","abstract"); m(ks,"<init>","()V"); for(String n:new String[]{"onDismissError","onDismissSucceeded","onDismissCancelled"}) m(ks,n,"()V");
    c("android/media/AudioPlaybackConfiguration","java/lang/Object",""); m("android/media/AudioPlaybackConfiguration","getAudioAttributes","()Landroid/media/AudioAttributes;");
    String af="android/media/AudioFocusRequest"; c(af,"java/lang/Object",""); c(af+"$Builder","java/lang/Object",""); m(af+"$Builder","<init>","(I)V"); m(af+"$Builder","setAudioAttributes","(Landroid/media/AudioAttributes;)L"+af+"$Builder;"); m(af+"$Builder","build","()L"+af+";");
    try(ZipFile z=new ZipFile(a[0]); ZipOutputStream o=new ZipOutputStream(new FileOutputStream(a[1]))){
      for(Enumeration<? extends ZipEntry> e=z.entries();e.hasMoreElements();){ ZipEntry en=e.nextElement(); if(!en.getName().endsWith(".class"))continue; byte[] b=z.getInputStream(en).readAllBytes(); String n=en.getName().replace(".class","");
        boolean touch=add.containsKey(n)&&!create.containsKey(n);
        if(touch||n.equals("android/media/AudioAttributes")||n.equals("android/service/media/MediaBrowserService$BrowserRoot")||n.equals("android/media/AudioManager")){ ClassWriter w=new ClassWriter(0); new ClassReader(b).accept(w,0);
          if(touch) for(String[] x:add.get(n)){ MethodVisitor v=w.visitMethod(P,x[0],x[1],x[1].endsWith("List;")&&x[0].contains("Playback")?"()Ljava/util/List<Landroid/media/AudioPlaybackConfiguration;>;":null,null); body(v,x[0],x[1],"java/lang/Object"); }
          if(n.endsWith("BrowserRoot")&&!new String(b,"ISO-8859-1").contains("EXTRA_RECENT")) w.visitField(P|S|F,"EXTRA_RECENT","Ljava/lang/String;",null,"android.service.media.extra.RECENT").visitEnd();
          if(n.endsWith("AudioAttributes")&&!new String(b,"ISO-8859-1").contains("USAGE_ASSISTANT\u0001")) w.visitField(P|S|F,"USAGE_ASSISTANT","I",null,16).visitEnd();
          inner(w,n); w.visitEnd(); b=w.toByteArray(); }
        o.putNextEntry(new ZipEntry(en.getName())); o.write(b); }
      for(Map.Entry<String,String[]> e:create.entrySet()){ ClassWriter w=new ClassWriter(0); int f=P|(e.getValue()[1].equals("abstract")?A:0); w.visit(Opcodes.V1_7,f|Opcodes.ACC_SUPER,e.getKey(),null,e.getValue()[0],null);
        int i=e.getKey().lastIndexOf('$'); if(i>0) w.visitInnerClass(e.getKey(),e.getKey().substring(0,i),e.getKey().substring(i+1),f|S);
        for(String[] x:add.getOrDefault(e.getKey(),List.of())) body(w.visitMethod(P,x[0],x[1],x[0].equals("onPlaybackConfigChanged")?"(Ljava/util/List<Landroid/media/AudioPlaybackConfiguration;>;)V":null,null),x[0],x[1],e.getValue()[0]);
        inner(w,e.getKey()); w.visitEnd(); o.putNextEntry(new ZipEntry(e.getKey()+".class")); o.write(w.toByteArray()); }
    } } }
