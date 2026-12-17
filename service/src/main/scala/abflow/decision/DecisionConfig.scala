package abflow.decision

import abflow.config.ConfigValues
import zio.*

final case class DecisionConfig(timeout: Duration, maxOffers: Int, maxProductRows: Int)

object DecisionConfig:
  val descriptor: Config[DecisionConfig] =
    (ConfigValues.positive("timeout-ms") ++ ConfigValues.positive("max-offers") ++ ConfigValues.positive("max-product-rows"))
      .map { (timeout, maxOffers, maxRows) => DecisionConfig(timeout.millis, maxOffers, maxRows) }
      .nested("decision")
