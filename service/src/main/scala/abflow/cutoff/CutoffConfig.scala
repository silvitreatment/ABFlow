package abflow.cutoff

import abflow.config.ConfigValues
import zio.*

final case class CutoffConfig(loadTimeout: Duration, fallback: BigDecimal)

object CutoffConfig:
  val descriptor: Config[CutoffConfig] =
    (ConfigValues.positive("lookup-timeout-ms") ++ Config.bigDecimal("fallback"))
      .map { (timeout, fallback) =>
        CutoffConfig(timeout.millis, fallback)
      }.nested("cutoff")
