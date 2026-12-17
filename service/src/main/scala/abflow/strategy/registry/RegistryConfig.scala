package abflow.strategy.registry

import abflow.config.ConfigValues
import zio.*

final case class RegistryConfig(refreshInterval: Duration, maxSnapshotAge: Duration, loadTimeout: Duration)

object RegistryConfig:
  val descriptor: Config[RegistryConfig] =
    (ConfigValues.positive("refresh-seconds") ++ ConfigValues.positive("max-snapshot-age-seconds") ++
      ConfigValues.positive("load-timeout-ms"))
      .map { (refresh, maxAge, timeout) => RegistryConfig(refresh.seconds, maxAge.seconds, timeout.millis) }
      .validate("max-snapshot-age-seconds must exceed refresh-seconds")(config =>
        config.maxSnapshotAge.compareTo(config.refreshInterval) > 0
      ).nested("registry")
