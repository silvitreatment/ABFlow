package abflow.adapters.http

import abflow.config.HttpConfig
import zio.*
import zio.http.Server

object HttpServer:
  val configLayer: URLayer[HttpConfig, Server.Config] =
    ZLayer.fromFunction((config: HttpConfig) => Server.Config.default.binding(config.host, config.port))
