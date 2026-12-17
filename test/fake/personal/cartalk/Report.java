package personal.cartalk; class Report { static boolean loud=Boolean.getBoolean("loud"); static void add(String s){ if(loud)System.out.println("      "+(android.os.Handler.now%1000000)+"  "+s);} }
