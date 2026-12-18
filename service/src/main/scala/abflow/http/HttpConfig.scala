package abflow.http

import zio.{Config, URLayer, ZLayer}
import zio.http.Server

final case class HttpConfig(host: String, port: Int)

object HttpConfig:
  val descriptor: Config[HttpConfig] =
    (Config.string("host").validate("must be nonempty")(_.trim.nonEmpty) ++
      Config.int("port").validate("must be between 1 and 65535")(port => port > 0 && port <= 65535))
      .map(HttpConfig.apply).nested("http")

  val serverLayer: URLayer[HttpConfig, Server.Config] =
    ZLayer.fromFunction((config: HttpConfig) => Server.Config.default.binding(config.host, config.port))
