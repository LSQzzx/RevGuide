import ghidra.*;
import java.io.File;
public class Boot {
    public static void main(String[] args) throws Exception {
        var base = new File(Boot.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParentFile();
        String home = System.getProperty("rev.home", System.getProperty("user.home")+"/Library/Application Support/RevGuide");
        System.setProperty("rev.home", home);
        System.setProperty("apple.awt.application.name", "RevGuide");
        for (var key : new String[]{"settings","cache","temp"}) {
            var dir = new File(home,key);
            dir.mkdirs();
            System.setProperty("application."+key+"dir",dir.getAbsolutePath());
        }
        var layout = GhidraLauncher.initializeGhidraEnvironment();
        var loader = (GhidraClassLoader)ClassLoader.getSystemClassLoader();
        for (var jar : new File(base,"lib").listFiles()) {
            if(jar.getName().endsWith(".jar")) loader.addPath(jar.getAbsolutePath());
        }
        ((GhidraLaunchable)loader.loadClass("rev.Launcher").getConstructor().newInstance()).launch(layout,args);
    }
}
