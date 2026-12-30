package descentmines;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;

/** Short-lived, non-ticking tickets only for the footprint of one server-selected offer. */
final class SurveyChunks {
  private static final TicketType<UUID> TYPE =
      TicketType.create("descent_mines_survey", UUID::compareTo, 600);
  private final UUID key = UUID.randomUUID();
  private final Set<ChunkPos> chunks = new HashSet<>();
  private final ServerLevel level;
  final long started;

  SurveyChunks(ServerLevel level, SurveyMenu.Route route) {
    this.level = level;
    started = level.getGameTime();
    var tip = route.tip();
    for (int i = tip.existing() ? 4 : -7; i <= (tip.existing() ? 12 : route.length()); i++) {
      var at = i < 0 ? tip.pos().relative(tip.direction(), i) : route.at(i);
      var side = route.heading(i).getClockWise();
      for (int j = -3; j <= (tip.twin() ? 7 : 3); j++) add(at.relative(side, j));
      if (i == route.pivot() && route.turns())
        for (int x = -4; x <= 4; x++)
          for (int z = -4; z <= 4; z++) add(route.center(i).offset(x, 0, z));
    }
    for (int i = 1; i <= Math.abs(route.spur()); i++)
      for (int j = -3; j <= 3; j++) add(route.branch(i).relative(tip.direction(), j));
    for (var c : chunks) level.getChunkSource().addRegionTicket(TYPE, c, 0, key);
  }

  private void add(BlockPos at) {
    if (level.getWorldBorder().isWithinBounds(at)) chunks.add(new ChunkPos(at));
  }

  boolean ready() {
    for (var c : chunks) if (level.getChunkSource().getChunkNow(c.x, c.z) == null) return false;
    return true;
  }

  void release() {
    for (var c : chunks) level.getChunkSource().removeRegionTicket(TYPE, c, 0, key);
    chunks.clear();
  }
}
