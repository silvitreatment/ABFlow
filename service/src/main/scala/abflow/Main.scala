package abflow

import abflow.config.{AppConfig, RuntimeEnvironment}
import abflow.cutoff.CutoffServiceImpl
import abflow.cutoff.postgres.CutoffRepositoryImpl
import abflow.db.{RegistryTransactor, RuntimeTransactionImpl}
import abflow.dco.DcoStubImpl
import abflow.decision.DecisionServiceImpl
import abflow.decision.shadow.ShadowJobsDaemon
import abflow.demo.DemoTrafficRepository
import abflow.http.HttpConfig
import abflow.http.admin.{DemoTrafficEndpoint, StrategyPublicationEndpoint}
import abflow.http.v2.DecisionEndpoints
import abflow.strategy.execution.cleanup.RequestCleanupDaemon
import abflow.strategy.execution.cleanup.postgres.RequestCleanupRepositoryImpl
import abflow.strategy.execution.postgres.StrategyExecutionRepositoryImpl
import abflow.strategy.registry.StrategyRefreshDaemon
import abflow.strategy.registry.postgres.StrategyRepositoryImpl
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
    ZIO.scoped {
      for
        _ <- RequestCleanupDaemon.run.forkScoped
        decisions <- ZIO.service[DecisionEndpoints]
        publication <- ZIO.service[StrategyPublicationEndpoint]
        demo <- ZIO.service[DemoTrafficEndpoint]
        routes = decisions.routes ++ publication.routes
        _ <- Server.serve(if profile == RuntimeEnvironment.Dev then routes ++ demo.routes else routes)
      yield ()
    }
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
        DcoStubImpl.layer,
        ShadowJobsDaemon.layer,
        DecisionServiceImpl.layer,
        DecisionEndpoints.layer,
        StrategyPublicationEndpoint.layer,
        DemoTrafficRepository.layer,
        DemoTrafficEndpoint.layer,
        HttpConfig.serverLayer,
        Server.live
      )
