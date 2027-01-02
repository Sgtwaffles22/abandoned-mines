package terramines;

import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.api.registry.CreateRegistries;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.source.SingleLineDisplaySource;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import java.util.function.Function;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

final class CrawlerDisplay extends SingleLineDisplaySource {
  private final String key;
  private final Function<CrawlerMotor,String> read;
  private CrawlerDisplay(String name,Function<CrawlerMotor,String> value) {
    key=name;
    read=value;
  }
  static void register(IEventBus bus) {
    var sources=DeferredRegister.create(CreateRegistries.DISPLAY_SOURCE,"terra_mines");
    sources.register("xl8_state",()->new CrawlerDisplay("state",m->m.fault()?m.reason():m.completed()?"Complete":m.phase().name()));
    sources.register("xl8_cargo",()->new CrawlerDisplay("cargo",m->m.items()+" items / "+m.occupied()+" of "+m.slots()+" slots"));
    sources.register("xl8_progress",()->new CrawlerDisplay("progress",m->m.metres+"/"+m.total+" m"));
    sources.register("xl8_rate",()->new CrawlerDisplay("rate",m->(m.runTicks==0?0:m.produced*1200L/m.runTicks)+" items/min"));
    sources.register("xl8_service",()->new CrawlerDisplay("service",m->!m.service().enabled()?"Wear off":m.service().busy()?"Servicing":m.service().minimum()+"% condition"));
    var freight=sources.register("mine_freight",()->new CrawlerDisplay("freight",m->""));
    LegacyData.register(sources,bus);
    bus.addListener((FMLCommonSetupEvent event)->event.enqueueWork(()->{
      for(var entry:sources.getEntries()) {
        if(entry.get()!=freight.get()) DisplaySource.BY_BLOCK.add(CrawlerDock.BLOCK.get(),entry.get());
        DisplaySource.BY_BLOCK.add(CrawlerDock.CONTROL.get(),entry.get());
      }
    }));
  }
  @Override protected String getTranslationKey() { return key; }
  @Override protected boolean allowsLabeling(DisplayLinkContext context) { return true; }
  @Override public int getPassiveRefreshTicks() { return 10; }
  @Override protected MutableComponent provideLine(DisplayLinkContext context,DisplayTargetStats stats) {
    var be=context.getSourceBlockEntity();
    if(key.equals("freight") && be instanceof MiningStation.Console desk) return Component.literal(desk.ops.display());
    CrawlerMotor motor=be instanceof CrawlerMotor m?m:
        be instanceof MiningStation.Console c && c.getLevel() instanceof ServerLevel l?c.motor(l):null;
    return Component.literal(motor==null || motor.phase()==CrawlerMotor.Phase.EMPTY?"Offline":read.apply(motor));
  }
}
