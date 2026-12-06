package abflow.config

import zio.Config

final case class HttpConfig(host: String, port: Int)

object HttpConfig:
  val descriptor: Config[HttpConfig] =
    (Config.string("host").validate("must be nonempty")(_.trim.nonEmpty) ++
      Config.int("port").validate("must be between 1 and 65535")(port => port > 0 && port <= 65535))
      .map(HttpConfig.apply).nested("http")
