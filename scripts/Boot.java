import ghidra.*;
import java.io.File;
public class Boot {
    public static void main(String[] args) throws Exception {
        var base = new File(Boot.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParentFile();
        String home = System.getProperty("rev.home", System.getProperty("user.home")+"/Library/Application Support/RevGuide");
        if (args.length>0 && args[0].equals("--smoke") && System.getProperty("rev.home")==null) {
            home=java.nio.file.Files.createTempDirectory("revguide-smoke-").toString();
        }
        System.setProperty("rev.home", home);
        // TipOfTheDayPlugin consults JVM properties before reading saved Ghidra preferences.
        System.setProperty("SHOW_TIPS", "false");
        System.setProperty("apple.awt.application.name", "RevGuide");
        for (var key : new String[]{"settings","cache","temp"}) {
            var dir = new File(home,key);
            dir.mkdirs();
            System.setProperty("application."+key+"dir",dir.getAbsolutePath());
        }
        // Swing and Compose must publish the same frame during native split transitions.
        System.setProperty("compose.swing.render.on.graphics", "true");
        // SkiaSwingLayer otherwise waits for Metal and reads GPU pixels back for every Swing paint.
        if (System.getProperty("skiko.renderApi") == null) System.setProperty("skiko.renderApi", "SOFTWARE");
        var layout = GhidraLauncher.initializeGhidraEnvironment();
        var loader = (GhidraClassLoader)ClassLoader.getSystemClassLoader();
        for (var jar : new File(base,"lib").listFiles()) {
            if(jar.getName().endsWith(".jar")) loader.addPath(jar.getAbsolutePath());
        }
        ((GhidraLaunchable)loader.loadClass("rev.Launcher").getConstructor().newInstance()).launch(layout,args);
    }
}
