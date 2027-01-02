package testmod;

import static testmod.Probe.require;

import terramines.MineWorks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

/** Run on a fresh seed-0 minecraft:normal server with structures on and no terrain mod. */
public final class StandaloneProbe {
  static void checkLocateLinks(ServerLevel level) throws Exception {
    var server = level.getServer();
    var dispatcher = server.getCommands().getDispatcher();
    var messages = new java.util.ArrayList<Component>();
    var source = server.createCommandSourceStack().withSource(new CommandSource() {
      public void sendSystemMessage(Component message) { messages.add(message); }
      public boolean acceptsSuccess() { return true; }
      public boolean acceptsFailure() { return true; }
      public boolean shouldInformAdmins() { return false; }
    });
    for (String suffix : java.util.List.of("", " pine_hollow", " copper_crown", " drowned_works")) {
      messages.clear();
      String command = "terra locate mine" + suffix;
      require(dispatcher.execute(command, source) == 1 && messages.size() == 1, command);
      var message = messages.getFirst();
      var links = message.getSiblings().stream().filter(c -> c.getStyle().getClickEvent() != null).toList();
      require(links.size() == 1 && message.getStyle().getClickEvent() == null, "only coordinates clickable");
      var link = links.getFirst();
      var style = link.getStyle();
      require(style.getColor() != null && style.getColor().getValue() == ChatFormatting.GREEN.getColor(), "green link");
      require(style.getHoverEvent() != null && style.getHoverEvent().getAction() == HoverEvent.Action.SHOW_TEXT, "hover hint");
      var click = style.getClickEvent();
      require(click.getAction() == ClickEvent.Action.SUGGEST_COMMAND, "must suggest, never run");
      String tp = click.getValue();
      require(tp.matches("/tp @s -?[0-9]+ -?[0-9]+ -?[0-9]+"), tp);
      require(link.getString().equals("[" + tp.substring(7).replace(" ", ", ") + "]"), link.getString() + " vs " + tp);
      // /tp redirects to /teleport, so the executable node is in the child context.
      var parsed = dispatcher.parse(tp.substring(1), source);
      require(!parsed.getReader().canRead() && parsed.getContext().getLastChild().getCommand() != null, "parse " + tp);
      System.out.println("PROBE PASS " + command + " " + link.getString() + " suggests " + tp);
    }
  }

  public static void run(ServerLevel level) throws Exception {
    require(ModList.get().getMods().stream().noneMatch(m -> m.getDisplayName().equals("Terra Profunda")), "terrain mod present");
    require(level.getMinBuildHeight() == -64 && level.getMaxBuildHeight() == 320, "world height");
    var server = level.getServer();
    require(MineWorks.site(server.getLevel(net.minecraft.world.level.Level.NETHER), 0, 0) == null,
        "Nether site");
    var dispatcher = server.getCommands().getDispatcher();
    var source = server.createCommandSourceStack();
    checkLocateLinks(level);
    require(dispatcher.parse("terra widen_spur",source).getContext().getCommand()!=null,"spur command");
    require(dispatcher.parse("terra locate mine",source.withPermission(1)).getContext().getCommand()==null,"operator permission");
    int count = 0;
    for (int i = -3; i <= 3; i++)
      for (int j = -3; j <= 3; j++) {
        var site = MineWorks.site(level, i, j);
        if (site == null) continue;
        require(site.bottom() >= level.getMinBuildHeight() + 24, "floor " + site);
        require(site.top() - site.bottom() >= 64, "drop " + site);
        var stops = site.levels();
        require(stops.length == 2 && stops[0] == site.top() && stops[1] == site.bottom(), "stops");
        for (int k = 1; k < stops.length; k++) require(stops[k-1] > stops[k], "stop order");
        count++;
      }
    require(count > 0, "no sites");
    System.out.println("PROBE PASS normal Overworld locate, dimension and depth checks for " + count + " sites");
    YardProbe.run(level);
  }
}
