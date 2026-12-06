package abflow.config

import zio.*

final case class CutoffConfig(capacity: Int, ttl: Duration, failureTtl: Duration, loadTimeout: Duration, fallback: BigDecimal)

object CutoffConfig:
  val descriptor: Config[CutoffConfig] =
    (ConfigValues.positive("cache-capacity") ++ ConfigValues.positive("cache-ttl-seconds") ++
      ConfigValues.positive("failure-ttl-seconds") ++ ConfigValues.positive("lookup-timeout-ms") ++
      Config.bigDecimal("fallback"))
      .map { (capacity, ttl, failureTtl, timeout, fallback) =>
        CutoffConfig(capacity, ttl.seconds, failureTtl.seconds, timeout.millis, fallback)
      }.nested("cutoff")
