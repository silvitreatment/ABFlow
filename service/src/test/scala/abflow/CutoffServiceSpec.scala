package abflow

import abflow.config.CutoffConfig
import abflow.domain.*
import abflow.repository.{CutoffRepository, DatabaseFailure}
import abflow.service.{CutoffService, CutoffServiceImpl}
import zio.*
import zio.test.*

object CutoffServiceSpec extends ZIOSpecDefault:
  private val context = RequestContext(None, Some(Dolyame(None, None)), Some("Online"), None, None, None,
    Some("f9076d44-ab94-47ec-9913-ab1763ec1328"), Vector(ProductType.BNPL), None, Map.empty, None, None)

  private def offer(id: String, incoming: Option[BigDecimal]): Offer =
    Offer(id, ProductType.BNPL, None, None, None, None, None, None, incoming, None, None, None)

  private def service(repository: CutoffRepository): ZIO[Scope, Nothing, CutoffService] =
    ZLayer.make[CutoffService](
      CutoffServiceImpl.layer,
      ZLayer.succeed(repository),
      ZLayer.succeed(CutoffConfig(8, 1.minute, 2.seconds, 1.second, BigDecimal(7)))
    ).build.map(_.get[CutoffService])

  def spec = suite("Cutoff cache")(
    test("prioritizes the matched rule, shares lookups and reloads after TTL") {
      for
        calls <- Ref.make(0)
        rules <- Ref.make(CutoffValues(Some(12), Some(3)))
        cutoff <- service(key => calls.update(_ + 1) *> rules.get)
        first <- cutoff.resolve(context, Vector(offer("a", Some(9)), offer("b", None)))
        _ <- rules.set(CutoffValues(None, Some(3)))
        cached <- cutoff.resolve(context, Vector(offer("c", Some(9))))
        fetches <- calls.get
        _ <- TestClock.adjust(61.seconds)
        refreshed <- cutoff.resolve(context, Vector(offer("d", Some(9)), offer("e", None)))
        finalFetches <- calls.get
      yield assertTrue(
        first.map(_.cutoffNpv) == Vector(Some(BigDecimal(12)), Some(BigDecimal(12))),
        cached.head.cutoffNpv.contains(BigDecimal(12)),
        fetches == 1,
        refreshed.map(_.cutoffNpv) == Vector(Some(BigDecimal(9)), Some(BigDecimal(3))),
        finalFetches == 2
      )
    },
    test("falls back to the incoming value or emergency setting when storage fails") {
      for
        calls <- Ref.make(0)
        cutoff <- service(_ => calls.update(_ + 1) *>
          ZIO.fail(DatabaseFailure("Read Cutoff rules", "configuration error", retryable = false)))
        first <- cutoff.resolve(context, Vector(offer("a", Some(9)), offer("b", None)))
        _ <- cutoff.resolve(context, Vector(offer("c", None)))
        fetches <- calls.get
        _ <- TestClock.adjust(3.seconds)
        _ <- cutoff.resolve(context, Vector(offer("d", None)))
        finalFetches <- calls.get
      yield assertTrue(
        first.map(_.cutoffNpv) == Vector(Some(BigDecimal(9)), Some(BigDecimal(7))),
        fetches == 1,
        finalFetches == 2
      )
    }
  )
