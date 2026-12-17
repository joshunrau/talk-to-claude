package personal.cartalk; import android.os.*; import java.util.*; import personal.cartalk.core.*;
/** The simulated phone: the Claude app, a music app, spoken directions, calls and Android Auto. */
class Phone {
  enum Screen { CLOSED, CHAT, VOICE, PAUSED }
  static Screen screen; static boolean music, prompt, call, inCar, hasVoiceLabel, hasEndLabel, bannerIsButton, androidAutoGrabsFirst, alwaysGrabbed, closesOnBack; static long musicDiesAfter; /** Claude's voice mode is running, whatever its screen shows. */ static boolean alive, chatCoversVoice, voiceButtonReopens, diesOnce; static boolean hidden, claudeTakesBack, carTakesBack; /** Claude has the audio. Android gives it back to the music when Claude closes. */ static boolean musicWaits; static int cutOffs, broughtForward; static int taps, voicePresses, touches, backs, openedNew, openedAssistant; static long loadTime; static Handler h=new Handler(null); static boolean grabbedOnce;
  static void reset(){Handler.clear();seen.clear();staleFor=0;screen=Screen.CLOSED;music=prompt=call=false;inCar=hasVoiceLabel=hasEndLabel=bannerIsButton=androidAutoGrabsFirst=closesOnBack=true;alwaysGrabbed=grabbedOnce=false;taps=voicePresses=touches=backs=openedNew=openedAssistant=0;alive=chatCoversVoice=diesOnce=false;voiceButtonReopens=true;hidden=claudeTakesBack=carTakesBack=musicWaits=false;cutOffs=broughtForward=0;Sound.at=-100000;loadTime=1500;musicDiesAfter=700;android.app.KeyguardManager.locked=false;android.content.pm.PackageManager.claude=true;android.provider.Settings.Secure.assistant="com.google.android.googlequicksearchbox/x";}
  /** The app sees the screen as it was this long ago. Android's saved copy can be seconds old. */ static long staleFor; static final ArrayList<Object[]> seen=new ArrayList<>();
  static Screen seenScreen(){Screen r=screen; for(Object[] o:seen) if((Long)o[0]<=Handler.now-staleFor) r=(Screen)o[1]; return seen.isEmpty()?screen:r;}
  static void show(Screen s){if(seen.isEmpty())seen.add(new Object[]{0L,screen}); seen.add(new Object[]{Handler.now,s}); screen=s;h.post(()->Talk.get(null).claudeChanged());}
  static void open(String how){ hidden=false; if(how.equals("current")&&screen!=Screen.CLOSED){broughtForward++;h.postDelayed(()->show(screen),400);return;} if(how.equals("assistant")){openedAssistant++;h.postDelayed(Phone::voice,800);} else {openedNew++;h.postDelayed(()->{alive=false;giveBack();show(Screen.CHAT);},loadTime);} }
  static void takeAudio(){if(music){music=false;musicWaits=true;}}
  static void giveBack(){h.postDelayed(()->{if(!alive&&musicWaits){musicWaits=false;music=true;}},100);}
  static void hangUp(){alive=false;giveBack();show(Screen.CHAT);}
  static void voice(){ if(alive&&screen==Screen.CHAT&&!voiceButtonReopens)return; boolean again=alive; alive=true; takeAudio();
    if(diesOnce){diesOnce=false;show(Screen.VOICE);h.postDelayed(Phone::hangUp,1300);return;}
    if(chatCoversVoice&&!again){show(Screen.VOICE);h.postDelayed(()->{if(alive)show(Screen.CHAT);},300);return;}
    if(prompt||alwaysGrabbed||(androidAutoGrabsFirst&&!grabbedOnce)){grabbedOnce=true;show(Screen.PAUSED);} else show(Screen.VOICE); }
  /** Seen on a real phone: music started while Claude's voice mode is open goes straight back to paused. */
  static void startMusic(){music=true;musicWaits=false; Sound.musicStarted();
    // Two suspects from a real phone's log. Either one cuts the music off about 300 ms after it starts.
    if(claudeTakesBack&&alive){h.postDelayed(()->{if(alive&&music){takeAudio();cutOffs++;}},300);return;}
    if(carTakesBack)h.postDelayed(()->{if(music&&tilePlaying()){music=false;cutOffs++;}},300);
    if(screen==Screen.VOICE&&!hidden)show(Screen.PAUSED); h.postDelayed(()->{if(alive)takeAudio();},musicDiesAfter);}
  static void say(long ms){prompt=true; if(screen==Screen.VOICE)show(Screen.PAUSED); h.postDelayed(()->prompt=false,ms);}
  static void resume(){taps++; h.postDelayed(()->{ if(screen==Screen.PAUSED){takeAudio();show(Screen.VOICE); if(alwaysGrabbed||prompt)h.postDelayed(()->{if(screen==Screen.VOICE)show(Screen.PAUSED);},400);} },200);}
  static boolean tilePlaying(){return Talk.get(null).look()==personal.cartalk.core.Tile.Look.TALKING;}
  static UiNode n(String text,String label,boolean click,int l,int t,int r,int b){UiNode u=new UiNode();u.text=text;u.label=label;u.clickable=click;u.left=l;u.top=t;u.right=r;u.bottom=b;return u;}
  static ClaudeScreen ui(){ Screen screen=seenScreen(); if(screen==Screen.CLOSED||hidden)return new ClaudeScreen(new ArrayList<>());
    UiNode root=n("","",false,0,0,1080,2424);
    root.add(n("Earlier you said Claude showed \"Paused while another app is using audio. Tap to resume.\" and then asked for an unlock, with or without music","",true,54,500,1026,700));
    root.add(n("Claude keeps listening until you stop","",false,54,720,1026,800));
    if(screen==Screen.CHAT){ root.add(n("","Attach",true,60,2200,180,2320)); UiNode v=n("","",true,900,2200,1020,2320); if(hasVoiceLabel)v.add(n("","Voice Mode",false,930,2230,990,2290)); root.add(v); }
    else { UiNode sheet=n("","",!bannerIsButton,0,1045,1080,2424); root.add(sheet);
      if(screen==Screen.PAUSED){ UiNode card=n("","",bannerIsButton,56,1403,1025,1555); card.source="banner"; card.add(n("Paused while another app is using audio. Tap to resume.","",false,181,1430,860,1530)); card.add(n("","Dismiss",true,925,1452,980,1507)); sheet.add(card);} 
      sheet.add(n("","Microphone",true,461,1987,619,2145)); sheet.add(n("","Voice model: Opus",true,200,2197,442,2323)); sheet.add(n("","Mute Claude\u2019s voice",true,759,2197,885,2323)); UiNode x=n("",hasEndLabel?"Stop":"",true,901,2202,1017,2317); x.source="end"; sheet.add(x);} 
    return new ClaudeScreen(Collections.singletonList(root)); }
}
