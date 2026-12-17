package abflow.db

import abflow.config.ConfigValues
import zio.Config

final case class DatabaseConfig(
    jdbcUrl: String,
    connectTimeoutSeconds: Int,
    socketTimeoutSeconds: Int,
    registry: RegistryDatabaseConfig,
    runtime: RuntimeDatabaseConfig
)

final case class DatabaseCredentials(user: String, password: Config.Secret)
final case class RegistryDatabaseConfig(credentials: DatabaseCredentials, poolSize: Int, acquisitionTimeoutMs: Int)
final case class RuntimeDatabaseConfig(credentials: DatabaseCredentials, maxConnections: Int, statementTimeoutMs: Int, transactionTimeoutMs: Int)

object DatabaseConfig:
  private val credentials =
    (Config.string("user").validate("must be nonempty")(_.trim.nonEmpty) ++ Config.secret("password"))
      .map(DatabaseCredentials.apply)

  private val registry =
    (credentials ++ ConfigValues.positive("pool-size") ++
      Config.int("acquisition-timeout-ms").validate("must be at least 250 ms")(_ >= 250))
      .map(RegistryDatabaseConfig.apply).nested("registry")

  private val runtime =
    (credentials ++ ConfigValues.positive("max-connections") ++ ConfigValues.positive("statement-timeout-ms") ++
      ConfigValues.positive("transaction-timeout-ms"))
      .map(RuntimeDatabaseConfig.apply).nested("runtime")

  val descriptor: Config[DatabaseConfig] =
    (Config.string("jdbc-url").validate("must be a PostgreSQL JDBC URL")(_.startsWith("jdbc:postgresql:")) ++
      ConfigValues.positive("connect-timeout-seconds") ++ ConfigValues.positive("socket-timeout-seconds") ++
      registry ++ runtime).map(DatabaseConfig.apply).nested("database")
