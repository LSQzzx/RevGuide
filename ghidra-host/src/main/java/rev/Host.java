package rev;

import java.awt.*;
import java.io.File;
import java.util.concurrent.*;
import javax.swing.*;
import ghidra.app.decompiler.DecompInterface;
import ghidra.app.plugin.core.analysis.AutoAnalysisManager;
import ghidra.app.services.*;
import ghidra.app.util.importer.*;
import ghidra.framework.model.*;
import ghidra.framework.project.DefaultProjectManager;
import ghidra.framework.project.tool.*;
import ghidra.program.model.listing.*;
import ghidra.program.util.GhidraProgramUtilities;
import ghidra.util.task.TaskMonitor;

/** Owns one CodeBrowser and retains the original docking content and frame. */
public final class Host extends DefaultProjectManager {
    public static final TaskMonitor MON = TaskMonitor.DUMMY;
    public final Project project;
    public final GhidraTool tool;
    public final JFrame frame;
    public final JPanel browser = new JPanel(new BorderLayout());
    public final ProgramManager manager;
    public volatile Program active;
    public Runnable onClose = () -> {};
    public Host(File root) throws Exception {
        root.mkdirs();
        // IDE and script integrations expect AppInfo to own a project tool.
        var frontEnd = new ghidra.framework.main.FrontEndTool(this) {
            @Override public void close() { onClose.run(); }
        };
        var loc = new ProjectLocator(root.getAbsolutePath(), "Programs");
        project = loc.getMarkerFile().exists() ? openProject(loc,false,false) : createProject(loc,null,false);
        var template = (GhidraToolTemplate)getUserToolChest().getToolTemplate("CodeBrowser");
        var layout = template.getToolElement().getChild("ROOT_NODE");
        if (layout != null) {
            org.jdom2.Element listing=null;
            var nodes = layout.getDescendants(new org.jdom2.filter.ElementFilter("COMPONENT_INFO"));
            while(nodes.hasNext()) {
                var node = nodes.next();
                switch(node.getAttributeValue("NAME")) {
                    case "Console", "Program Tree", "DataTypes Provider" -> node.setAttribute("ACTIVE","false");
                    // The stock template still uses the old plugin owner. Match the real
                    // 12.1.2 provider so Strings stays docked instead of opening a new frame.
                    case "Defined Strings" -> node.setAttribute("OWNER", "DefinedStringsPlugin");
                    case "Listing" -> {
                        var pane = node.getParentElement();
                        listing = pane;
                        var split = pane.getParentElement();
                        if(split.getName().equals("SPLIT_NODE")) {
                            split.setAttribute("ORIENTATION","VERTICAL").setAttribute("DIVIDER_LOCATION","380");
                        }
                    }
                }
            }
            if(listing!=null && listing.getParentElement().getChildren().size()==2) {
                var parent=listing.getParentElement();
                parent.addContent(listing.detach());
            }
        }
        tool = new GhidraTool(project,template) {
            @Override protected void addExitAction() {}
            @Override public void close() { onClose.run(); }
        };
        // The native Tips action belongs to the hidden project window. Keep manual access.
        frontEnd.getGlobalActions().stream()
            .filter(action -> "Tips of the day".equals(action.getName()))
            .findFirst().ifPresent(tips -> {
                var action = new docking.action.DockingAction("Show Ghidra Tips", "RevGuide") {
                    @Override public void actionPerformed(docking.ActionContext context) {
                        tips.actionPerformed(context);
                    }
                };
                action.setMenuBarData(new docking.action.MenuData(new String[]{"Help","Tip of the Day"}));
                action.setHelpLocation(new ghidra.util.HelpLocation("Tool", "Tip_of_the_day"));
                tool.addAction(action);
            });
        manager = tool.getService(ProgramManager.class);
        frame = tool.getToolFrame();
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        var pane = frame.getContentPane();
        var shell=new JPanel(new BorderLayout()) {
            @Override protected void addImpl(Component c,Object constraints,int index){
                if(BorderLayout.NORTH.equals(constraints)) pane.add(c,constraints);
                else super.addImpl(c,constraints,index);
            }
            @Override public void remove(Component c) {
                if(c.getParent()==pane) pane.remove(c); else super.remove(c);
            }
        };
        frame.setContentPane(shell);
        browser.add(pane);
        shell.add(browser);
        frame.addPropertyChangeListener("title", e -> {
            if (!frame.getTitle().startsWith("RevGuide"))
                frame.setTitle("RevGuide — " + (active==null ? "Analysis Workspace" : active.getName()));
        });
    }
    public static <T> T edt(Callable<T> work) throws Exception {
        if(SwingUtilities.isEventDispatchThread()) return work.call();
        var future = new FutureTask<T>(work);
        SwingUtilities.invokeAndWait(future);
        return future.get();
    }
    public void show() {
        tool.setVisible(true);
        frame.setTitle("RevGuide — Analysis Workspace");
        var b = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(1600,b.width),Math.min(980,b.height));
        frame.setLocationRelativeTo(null);
    }
    public DomainFolder root() { return project.getProjectData().getRootFolder(); }
    public DomainFile importFile(File src, String id) throws Exception {
        var folder = root().createFolder(id);
        try(var loaded = ProgramLoader.builder().source(src).project(project)
                .projectFolderPath(folder.getPathname()).load()) {
            var p = loaded.getPrimaryDomainObject();
            int tx = p.startTransaction("Initial analysis");
            try {
                var analysis = AutoAnalysisManager.getAnalysisManager(p);
                analysis.initializeOptions();
                analysis.reAnalyzeAll(null);
                analysis.startAnalysis(MON);
                GhidraProgramUtilities.markProgramAnalyzed(p);
            } finally {p.endTransaction(tx,true);}
            loaded.save(MON);
            return p.getDomainFile();
        }
    }
    public void open(DomainFile file, boolean history) throws Exception {
        var p = (Program)(history ? file.getImmutableDomainObject(this,-1,MON) :
            file.getDomainObject(this,false,true,MON));
        try {
            edt(()->{
                if(active!=null && !manager.closeProgram(active,false)) throw new IllegalStateException("Close cancelled");
                manager.openProgram(p);
                active = p;
                return null;
            });
        } finally { p.release(this); }
    }
    public void pack(File dest) throws Exception {
        var file = active.getDomainFile();
        if(active.isChanged()) file.save(MON);
        file.packFile(dest,MON);
    }
    public DomainFile restore(File src,String id) throws Exception {
        return root().createFolder(id).createFile("program",src,MON);
    }
    public String decompile(Function f) {
        return decompile(f,null);
    }
    public String decompile(Function f, java.util.Map<String,String> lines) {
        var d = new DecompInterface();
        try {
            if (!d.openProgram(f.getProgram())) throw new IllegalStateException(d.getLastMessage());
            var result=d.decompileFunction(f,45,MON);
            if(!result.decompileCompleted()) throw new IllegalStateException(result.getErrorMessage());
            if (lines!=null && result.getCCodeMarkup()!=null) {
                for (var line : ghidra.app.decompiler.component.DecompilerUtils.toLines(result.getCCodeMarkup())) {
                    var text=new StringBuilder();
                    ghidra.program.model.address.Address anchor=null;
                    for (var token : line.getAllTokens()) {
                        text.append(token.getText());
                        var address=token.getMinAddress();
                        if (anchor==null && address!=null && f.getBody().contains(address)) anchor=address;
                    }
                    // A repeated statement cannot safely identify one instruction.
                    if (anchor!=null) lines.merge(text.toString().trim(),anchor.toString(true), (a,b) -> "");
                }
            }
            return result.getDecompiledFunction().getC();
        } finally { d.dispose(); }
    }
    public void shutdown() {
        manager.closeAllPrograms(true);
        tool.dispose();
        project.close();
    }
}
