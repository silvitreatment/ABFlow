package abflow.config

import zio.Config

private[abflow] object ConfigValues:
  def positive(key: String): Config[Int] =
    Config.int(key).validate("must be positive")(_ > 0)
