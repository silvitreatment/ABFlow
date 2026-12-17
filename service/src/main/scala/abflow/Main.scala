package abflow

import abflow.adapters.http.{DecisionEndpoints, HttpServer}
import abflow.config.{AppConfig, RuntimeEnvironment}
import abflow.daemons.{RequestCleanupDaemon, ShadowJobsDaemon, StrategyRefreshDaemon}
import abflow.db.{RegistryTransactor, RuntimeTransactionImpl}
import abflow.repository.postgres.*
import abflow.service.*
import zio.*
import zio.http.Server

object Main extends ZIOAppDefault:
  def run =
    for
      args <- getArgs
      env <- System.env("ABFLOW_ENV")
      name = args.collectFirst { case value if value.startsWith("--env=") => value.stripPrefix("--env=") }
        .orElse(env).getOrElse("prod")
      profile <- ZIO.fromEither(RuntimeEnvironment.parse(name))
      _ <- serve(profile)
    yield ()

  private def serve(profile: RuntimeEnvironment) =
    (ZIO.service[RequestCleanup] *> ZIO.serviceWithZIO[DecisionEndpoints](endpoints => Server.serve(endpoints.routes)))
      .provide(
        AppConfig.layer(profile),
        RegistryTransactor.layer,
        RuntimeTransactionImpl.layer,
        StrategyRepositoryImpl.layer,
        StrategyExecutionRepositoryImpl.layer,
        CutoffRepositoryImpl.layer,
        RequestCleanupRepositoryImpl.layer,
        StrategyRefreshDaemon.layer,
        CutoffServiceImpl.layer,
        RequestCleanupDaemon.layer,
        DcoStubImpl.layer,
        ShadowJobsDaemon.layer,
        DecisionServiceImpl.layer,
        DecisionEndpoints.layer,
        HttpServer.configLayer,
        Server.live
      )
