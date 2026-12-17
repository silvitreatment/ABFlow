package abflow.config

import zio.Config

final case class DcoConfig(mockKey: String, testPercent: Int)

object DcoConfig:
  val descriptor: Config[DcoConfig] =
    (Config.string("mock-key") ++ Config.int("mock-test-percent").validate("must be between 0 and 100") {
      percent => percent >= 0 && percent <= 100
    }).map { (key, percent) => DcoConfig(key.trim, percent) }
      .validate("dco.mock-key is required when mock-test-percent is positive") { config =>
        config.testPercent == 0 || config.mockKey.nonEmpty
      }.nested("dco")
