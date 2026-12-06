package abflow.service

import abflow.config.CutoffConfig
import abflow.domain.*
import abflow.repository.{CutoffRepository, DatabaseFailure}
import zio.*
import zio.cache.{Cache, Lookup}

import java.util.{Locale, UUID}
import scala.util.Try

final class CutoffServiceImpl private (cache: Cache[CutoffKey, DatabaseFailure, CutoffValues], config: CutoffConfig)
    extends CutoffService:
  def resolve(context: RequestContext, offers: Vector[Offer]): UIO[Vector[Offer]] =
    val point = context.pointId.flatMap(value =>
      Try(UUID.fromString(value)).toOption.filter(_.toString.equalsIgnoreCase(value))
    )
    val interface = context.interfaceType.map(_.kind)
    val channel = normalize(context.channel)
    ZIO.foreachPar(offers.map(_.product).distinct) { product =>
      cache.get(CutoffKey(product, interface, channel, point))
        .orElseSucceed(CutoffValues(None, None)).map(product -> _)
    }.map { values =>
      val byProduct = values.toMap
      offers.map(offer => offer.copy(cutoffNpv = Some(byProduct(offer.product).resolve(offer.cutoffNpv, config.fallback))))
    }

  private def normalize(value: Option[String]): Option[String] =
    value.map(_.trim.toUpperCase(Locale.ROOT)).filter(_.nonEmpty)

object CutoffServiceImpl:
  val layer: URLayer[CutoffRepository & CutoffConfig, CutoffService] =
    ZLayer.fromZIO {
      for
        repository <- ZIO.service[CutoffRepository]
        config <- ZIO.service[CutoffConfig]
        cache <- Cache.makeWith(
          capacity = config.capacity,
          lookup = Lookup { (key: CutoffKey) =>
            DatabaseResilience.bounded("Read Cutoff rules", config.loadTimeout)(repository.lookup(key))
              .tapError(error => ZIO.logWarning(error.getMessage))
          }
        )(exit => if exit.isSuccess then config.ttl else config.failureTtl)
      yield new CutoffServiceImpl(cache, config)
    }
