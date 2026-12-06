package abflow.db

import abflow.config.DatabaseConfig
import doobie.Transactor
import doobie.util.transactor.Strategy
import zio.*
import zio.interop.catz.*

import java.sql.{Connection, DriverManager}
import java.util.Properties

final class RuntimeTransactionImpl private (config: DatabaseConfig, permits: Semaphore) extends RuntimeTransaction:
  private val connect: Task[Connection] = ZIO.attemptBlocking {
    val runtime = config.runtime
    val properties = new Properties()
    properties.setProperty("user", runtime.credentials.user)
    properties.setProperty("password", runtime.credentials.password.value.mkString)
    properties.setProperty("connectTimeout", config.connectTimeoutSeconds.toString)
    properties.setProperty("socketTimeout", config.socketTimeoutSeconds.toString)
    properties.setProperty(
      "options",
      s"-c statement_timeout=${runtime.statementTimeoutMs} -c transaction_timeout=${runtime.transactionTimeoutMs}"
    )
    DriverManager.getConnection(config.jdbcUrl, properties)
  }

  def run[A](use: Transactor[Task] => Task[A]): Task[A] =
    permits.withPermit {
      ZIO.acquireReleaseWith(connect)(connection => ZIO.attemptBlocking(connection.close()).ignore) { connection =>
        // Individual Doobie calls share this transaction until the whole workspace is finished.
        val transactor = Transactor.fromConnection[Task](connection, None).copy(strategy0 = Strategy.void)
        ZIO.attemptBlocking(connection.setAutoCommit(false)) *>
          ZIO.suspendSucceed(use(transactor)).ensuring(ZIO.attemptBlocking(connection.rollback()).ignore)
      }
    }

object RuntimeTransactionImpl:
  val layer: URLayer[DatabaseConfig, RuntimeTransaction] =
    ZLayer.fromZIO {
      for
        config <- ZIO.service[DatabaseConfig]
        permits <- Semaphore.make(config.runtime.maxConnections.toLong)
      yield new RuntimeTransactionImpl(config, permits)
    }
