package abflow.http.admin

import abflow.db.DatabaseConfig
import abflow.http.ApiError
import abflow.strategy.registry.StrategyPublication
import abflow.strategy.registry.postgres.StrategyPublisher
import sttp.model.StatusCode
import sttp.tapir.Schema
import sttp.tapir.json.zio.*
import sttp.tapir.server.ziohttp.ZioHttpInterpreter
import sttp.tapir.ztapir.*
import zio.*
import zio.json.*

import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest

object StrategyPublicationEndpoint:
  private final case class SavedVersion(version: Int) derives JsonCodec, Schema

  val layer: URLayer[DatabaseConfig, StrategyPublicationEndpoint] =
    ZLayer.fromZIO {
      for
        config <- ZIO.service[DatabaseConfig]
        token <- System.env("ABFLOW_PUBLICATION_TOKEN").orDie
        password <- System.env("ABFLOW_PUBLISHER_PASSWORD").orDie
        permit <- Semaphore.make(1)
        access = for
          key <- token.filter(_.nonEmpty)
          secret <- password.filter(_.nonEmpty)
        yield key -> new StrategyPublisher(config, secret)
      yield new StrategyPublicationEndpoint(access, permit)
    }

final class StrategyPublicationEndpoint private (access: Option[(String, StrategyPublisher)], permit: Semaphore):
  import StrategyPublicationEndpoint.SavedVersion

  private val secured = endpoint
    .securityIn(header[Option[String]]("Authorization"))
    .errorOut(statusCode.and(jsonBody[ApiError]))
    .zServerSecurityLogic[Any, StrategyPublisher] { authorization =>
      access match
        case None =>
          ZIO.fail(StatusCode.ServiceUnavailable -> ApiError("PUBLICATION_DISABLED", "Сохранение в БД не настроено."))
        case Some((token, _)) if !authorization.exists(value =>
              MessageDigest.isEqual(value.getBytes(UTF_8), s"Bearer $token".getBytes(UTF_8))
            ) =>
          ZIO.fail(StatusCode.Unauthorized -> ApiError("UNAUTHORIZED", "Проверьте ключ публикации."))
        case Some((_, publisher)) =>
          ZIO.succeed(publisher)
    }

  private val session = secured.get
    .in("admin" / "session")
    .out(header("Cache-Control", "no-store"))
    .out(stringBody)
    .serverLogic[Any](_ => _ => ZIO.succeed("publisher"))

  private val save = secured.post
    .in("admin" / "strategies" / "versions")
    .in(jsonBody[StrategyPublication])
    .out(jsonBody[SavedVersion])
    .serverLogic[Any] { publisher => publication =>
      if !publication.valid then
        ZIO.fail(StatusCode.BadRequest -> ApiError("INVALID_STRATEGY", "Проверьте содержимое стратегии."))
      else
        permit.withPermit(publisher.save(publication)).timeoutFail(new java.util.concurrent.TimeoutException)(20.seconds)
          .tapError(error => ZIO.logWarning(s"Strategy publication failed: ${error.getClass.getSimpleName}"))
          .mapError(_ => StatusCode.ServiceUnavailable -> ApiError("DATABASE_UNAVAILABLE", "Не удалось сохранить стратегию в БД."))
          .flatMap {
            case Some(version) => ZIO.succeed(SavedVersion(version))
            case None => ZIO.fail(StatusCode.Conflict -> ApiError("VERSION_CONFLICT", "Конфликт номеров версий. Повторите сохранение."))
          }
    }

  val routes = ZioHttpInterpreter().toHttp[Any](List(session, save))
