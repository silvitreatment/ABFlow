package abflow.strategy.execution.cleanup

import abflow.config.ConfigValues
import zio.*

final case class CleanupConfig(interval: Duration, retentionSeconds: Int, batchSize: Int, timeout: Duration)

object CleanupConfig:
  val descriptor: Config[CleanupConfig] =
    (ConfigValues.positive("interval-seconds") ++ ConfigValues.positive("retention-seconds") ++
      Config.int("batch-size").validate("must be between 1 and 10000")(size => size > 0 && size <= 10000) ++
      ConfigValues.positive("timeout-ms"))
      .map { (interval, retention, batch, timeout) => CleanupConfig(interval.seconds, retention, batch, timeout.millis) }
      .nested("cleanup")
