package abflow.decision.shadow

import abflow.config.ConfigValues
import zio.Config

final case class ShadowConfig(queueCapacity: Int, workers: Int)

object ShadowConfig:
  val descriptor: Config[ShadowConfig] =
    (ConfigValues.positive("queue-capacity") ++ ConfigValues.positive("workers"))
      .map(ShadowConfig.apply).nested("shadow")
