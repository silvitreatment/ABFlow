package abflow.config

import abflow.cutoff.CutoffConfig
import abflow.db.DatabaseConfig
import abflow.dco.DcoConfig
import abflow.decision.DecisionConfig
import abflow.decision.shadow.ShadowConfig
import abflow.http.HttpConfig
import abflow.strategy.execution.cleanup.CleanupConfig
import abflow.strategy.registry.RegistryConfig
import com.typesafe.config.{ConfigFactory, ConfigParseOptions}
import zio.*
import zio.config.typesafe.TypesafeConfigProvider

final case class AppConfig(
    http: HttpConfig,
    database: DatabaseConfig,
    registry: RegistryConfig,
    decision: DecisionConfig,
    shadow: ShadowConfig,
    cutoff: CutoffConfig,
    cleanup: CleanupConfig,
    dco: DcoConfig
)

object AppConfig:
  val descriptor: Config[AppConfig] =
    (HttpConfig.descriptor ++ DatabaseConfig.descriptor ++ RegistryConfig.descriptor ++
      DecisionConfig.descriptor ++ ShadowConfig.descriptor ++ CutoffConfig.descriptor ++ CleanupConfig.descriptor ++
      DcoConfig.descriptor)
      .map(AppConfig.apply)
      .validate("database.runtime.statement-timeout-ms must be below database.socket-timeout-seconds") { config =>
        config.database.runtime.statementTimeoutMs < config.database.socketTimeoutSeconds.toLong * 1000
      }
      .validate("decision.timeout-ms must cover database.runtime.statement-timeout-ms") { config =>
        config.decision.timeout.toMillis >= config.database.runtime.statementTimeoutMs
      }
      .validate("runtime transaction timeout must exceed the statement timeout and be below request retention") { config =>
        val runtime = config.database.runtime
        runtime.transactionTimeoutMs > runtime.statementTimeoutMs &&
          runtime.transactionTimeoutMs < config.cleanup.retentionSeconds.toLong * 1000
      }
      .nested("abflow")

  def layer(environment: RuntimeEnvironment): ZLayer[Any, Throwable, HttpConfig & DatabaseConfig & RegistryConfig & DecisionConfig & ShadowConfig & CutoffConfig & CleanupConfig & DcoConfig] =
    ZLayer.fromZIOEnvironment {
      ZIO.attempt {
        val profile = ConfigFactory.parseResources(
          s"environments/${environment.profile}.conf", ConfigParseOptions.defaults().setAllowMissing(false)
        )
        val resolved = ConfigFactory.defaultOverrides()
          .withFallback(ConfigFactory.defaultApplication())
          .withFallback(profile)
          .withFallback(ConfigFactory.defaultReferenceUnresolved())
          .resolve()
        TypesafeConfigProvider.fromTypesafeConfig(resolved)
      }.flatMap(_.load(descriptor)).map { config =>
        ZEnvironment(config.http).add(config.database).add(config.registry).add(config.decision)
          .add(config.shadow).add(config.cutoff).add(config.cleanup).add(config.dco)
      }
    }
