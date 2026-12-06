package abflow

import abflow.adapters.http.DecisionEndpoints
import abflow.adapters.postgres.{Postgres, PostgresStrategyExecution, PostgresStrategyRepository}
import abflow.application.{Dco, DecisionService, ShadowJobs, StrategyRegistry}
import zio.*
import zio.http.Server

object Main extends ZIOAppDefault:
  private final case class Settings(
      jdbc: String,
      registryPassword: String,
      runtimePassword: String,
      port: Int,
      refreshSeconds: Int,
      maxSnapshotAgeSeconds: Int,
      maxRuntimeConnections: Int,
      statementTimeoutMs: Int,
      decisionTimeoutMs: Int
  )

  private def positive(name: String, default: Int): Config[Int] =
    Config.int(name).withDefault(default).validate(s"$name must be positive")(_ > 0)

  private val config: Config[Settings] = (
    Config.string("ABFLOW_JDBC_URL") ++ Config.string("ABFLOW_REGISTRY_PASSWORD") ++
      Config.string("ABFLOW_RUNTIME_PASSWORD") ++ positive("ABFLOW_PORT", 8080) ++
      positive("ABFLOW_REFRESH_SECONDS", 2) ++ positive("ABFLOW_MAX_SNAPSHOT_AGE_SECONDS", 15) ++
      positive("ABFLOW_MAX_RUNTIME_CONNECTIONS", 8) ++ positive("ABFLOW_STATEMENT_TIMEOUT_MS", 2000) ++
      positive("ABFLOW_DECISION_TIMEOUT_MS", 4500)
  ).map { (jdbc, registryPassword, runtimePassword, port, refresh, maxAge, maxConnections, timeout, deadline) =>
    Settings(jdbc, registryPassword, runtimePassword, port, refresh, maxAge, maxConnections, timeout, deadline)
  }

  def run = ZIO.scoped {
    for
      settings <- ZIO.config(config).withConfigProvider(ConfigProvider.fromEnv())
      _ <- ZIO.fail(new IllegalArgumentException("Invalid port, snapshot age or statement timeout")).when(
        settings.port > 65535 || settings.refreshSeconds >= settings.maxSnapshotAgeSeconds ||
          settings.statementTimeoutMs >= 15000 || settings.decisionTimeoutMs < settings.statementTimeoutMs
      )
      xa <- Postgres.pooled(settings.jdbc, Postgres.Credentials("abflow_registry", settings.registryPassword), 2)
      registry <- StrategyRegistry.start(PostgresStrategyRepository(xa),
        settings.refreshSeconds.seconds, settings.maxSnapshotAgeSeconds.seconds)
      permits <- Semaphore.make(settings.maxRuntimeConnections.toLong)
      executor = new PostgresStrategyExecution(settings.jdbc,
        Postgres.Credentials("abflow_runtime", settings.runtimePassword), permits, settings.statementTimeoutMs)
      shadows <- ShadowJobs.start(capacity = 128, workers = 2)
      endpoints = DecisionEndpoints(
        DecisionService(registry, executor, Dco.stub, shadows, settings.decisionTimeoutMs.millis), registry
      )
      _ <- Server.serve(endpoints.routes).provide(Server.defaultWithPort(settings.port))
    yield ()
  }
