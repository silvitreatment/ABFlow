package abflow.http.v2

import abflow.decision.{DecisionError, DecisionService}
import abflow.http.ApiError
import abflow.strategy.registry.StrategyRegistry
import sttp.model.StatusCode
import sttp.tapir.json.zio.*
import sttp.tapir.server.ziohttp.ZioHttpInterpreter
import sttp.tapir.ztapir.*
import zio.*

import java.util.UUID
import scala.util.Try

final class DecisionEndpoints(service: DecisionService, registry: StrategyRegistry):
  private val base = endpoint.errorOut(statusCode.and(jsonBody[ApiError]))
  private val requestIdHeader = header[Option[String]]("X-Request-Id")

  private val select = base.post
    .in("v2" / "product_selection")
    .in(requestIdHeader)
    .in(jsonBody[ProductSelectionRequestV2])
    .out(jsonBody[ProductSelectionResponseV2])
    .zServerLogic[Any] { (headerValue, request) =>
      val context = V2DecisionMapper.selectionContext(request)
      (for
        id <- requestId(headerValue)
        selection <- service.select(context, id)
      yield V2DecisionMapper.selectionResponse(selection, request.partner, context.pointId)).mapError(httpError)
    }

  private val process = base.post
    .in("v2" / "offer_processing")
    .in(requestIdHeader)
    .in(jsonBody[OfferProcessingRequestV2])
    .out(jsonBody[OfferProcessingResponseV2])
    .zServerLogic[Any] { (headerValue, request) =>
      val (context, offers) = V2DecisionMapper.processingInput(request)
      (for
        id <- requestId(headerValue)
        result <- service.process(request.strategyId, context, id, offers)
      yield V2DecisionMapper.processingResponse(request, result)).mapError(httpError)
    }

  private val readiness = base.get.in("health" / "ready").out(stringBody).zServerLogic[Any] { _ =>
    registry.current.as("ready").mapError(_ => httpError(DecisionError.RegistryUnavailable))
  }

  val routes = ZioHttpInterpreter().toHttp[Any](List(select, process, readiness))

  private def requestId(value: Option[String]): IO[DecisionError, UUID] =
    value match
      case None => Random.nextUUID
      case Some(raw) => ZIO.fromTry(Try(UUID.fromString(raw)).filter(_.toString.equalsIgnoreCase(raw)))
        .orElseFail(DecisionError.InvalidRequestId)

  private def httpError(error: DecisionError): (StatusCode, ApiError) =
    error match
      case DecisionError.RegistryUnavailable =>
        StatusCode.ServiceUnavailable -> ApiError("REGISTRY_UNAVAILABLE", error.message)
      case _ =>
        StatusCode.BadRequest -> ApiError("BAD_REQUEST", error.message)

object DecisionEndpoints:
  val layer: URLayer[DecisionService & StrategyRegistry, DecisionEndpoints] =
    ZLayer.fromFunction(new DecisionEndpoints(_, _))
