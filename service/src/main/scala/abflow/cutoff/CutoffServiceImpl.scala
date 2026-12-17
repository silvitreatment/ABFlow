package abflow.cutoff

import abflow.db.{DatabaseFailure, DatabaseResilience}
import abflow.decision.offer.Offer
import abflow.decision.request.RequestContext
import zio.*

import java.util.{Locale, UUID}
import scala.util.Try

final class CutoffServiceImpl private (
    repository: CutoffRepository,
    config: CutoffConfig
) extends CutoffService:
  def resolve(context: RequestContext, offers: Vector[Offer]): UIO[Vector[Offer]] =
    val point = context.pointId.flatMap(value =>
      Try(UUID.fromString(value)).toOption.filter(_.toString.equalsIgnoreCase(value))
    )
    val interface = context.interfaceType.map(_.kind)
    val channel = context.channel.map(_.trim.toUpperCase(Locale.ROOT)).filter(_.nonEmpty)
    for
      matches <- ZIO.foreachPar(offers.map(_.product).distinct) { product =>
        ZIO.foreach(point) { id =>
          load("Read point Cutoff rules")(repository.rulesForPoint(PointCutoffKey(product, id))).option
        }.map(rules => product -> rules.flatten.flatMap(_.find(interface, channel)))
      }
      byProduct = matches.toMap
      defaults <- load("Read default Cutoff rules")(repository.defaults).orElseSucceed(CutoffDefaults.empty)
        .when(matches.exists(_._2.isEmpty))
        .map(_.getOrElse(CutoffDefaults.empty))
    yield offers.map { offer =>
      val cutoff = byProduct.get(offer.product).flatten.map(BigDecimal(_)).getOrElse {
        defaults.resolve(offer.product, offer.cutoffNpv, config.fallback)
      }
      offer.copy(cutoffNpv = Some(cutoff))
    }

  private def load[A](operation: String)(query: IO[DatabaseFailure, A]): IO[DatabaseFailure, A] =
    DatabaseResilience.bounded(operation, config.loadTimeout)(query)
      .tapError(error => ZIO.logWarning(error.getMessage))

object CutoffServiceImpl:
  val layer: URLayer[CutoffRepository & CutoffConfig, CutoffService] =
    ZLayer.fromFunction(new CutoffServiceImpl(_, _))
