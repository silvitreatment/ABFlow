package abflow.cutoff

import abflow.db.DatabaseFailure
import abflow.decision.offer.Offer
import abflow.decision.product.ProductType
import abflow.decision.request.{Dolyame, InterfaceKind, RequestContext}
import zio.*
import zio.test.*

import java.util.UUID

object CutoffServiceSpec extends ZIOSpecDefault:
  private val point = UUID.fromString("f9076d44-ab94-47ec-9913-ab1763ec1328")
  private val context = RequestContext(None, Some(Dolyame(None, None)), Some("Online"), None, None, None,
    Some(point.toString), Vector(ProductType.BNPL), None, Map.empty, None, None)
  private val noPointRules = PointCutoffRules(Map.empty)
  private val failure = DatabaseFailure("Read Cutoff rules", "configuration error", retryable = false)

  private def offer(id: String, incoming: Option[BigDecimal]): Offer =
    Offer(id, ProductType.BNPL, None, None, None, None, None, None, incoming, None, None, None)

  private def service(
      pointRules: PointCutoffKey => IO[DatabaseFailure, PointCutoffRules],
      fallbackRules: IO[DatabaseFailure, CutoffDefaults]
  ): ZIO[Scope, Nothing, CutoffService] =
    val repository = new CutoffRepository:
      def rulesForPoint(key: PointCutoffKey): IO[DatabaseFailure, PointCutoffRules] = pointRules(key)
      def defaults: IO[DatabaseFailure, CutoffDefaults] = fallbackRules

    ZLayer.make[CutoffService](
      CutoffServiceImpl.layer,
      ZLayer.succeed(repository),
      ZLayer.succeed(CutoffConfig(1.second, BigDecimal(7)))
    ).build.map(_.get[CutoffService])

  def spec = suite("Cutoff lookup")(
    test("matches all three point levels and reads changed rules on the next request") {
      for
        calls <- Ref.make(0)
        rules <- Ref.make(PointCutoffRules(Map(
          CutoffScope(Some(InterfaceKind.DOLYAME), Some("ONLINE")) -> 12,
          CutoffScope(None, Some("ONLINE")) -> 10,
          CutoffScope(None, None) -> 8
        )))
        cutoff <- service(_ => calls.update(_ + 1) *> rules.get, ZIO.dieMessage("No fallback expected"))
        first <- cutoff.resolve(context, Vector(offer("a", Some(9)), offer("b", None)))
        firstFetches <- calls.get
        otherInterface <- cutoff.resolve(context.copy(interfaceType = None), Vector(offer("c", None)))
        otherChannel <- cutoff.resolve(context.copy(channel = Some("Offline")), Vector(offer("d", None)))
        _ <- rules.set(PointCutoffRules(Map(CutoffScope(None, None) -> 5)))
        refreshed <- cutoff.resolve(context, Vector(offer("e", None)))
        finalFetches <- calls.get
      yield assertTrue(
        first.map(_.cutoffNpv) == Vector(Some(BigDecimal(12)), Some(BigDecimal(12))),
        otherInterface.head.cutoffNpv.contains(BigDecimal(10)),
        otherChannel.head.cutoffNpv.contains(BigDecimal(8)),
        firstFetches == 1,
        refreshed.head.cutoffNpv.contains(BigDecimal(5)),
        finalFetches == 4
      )
    },
    test("loads defaults once per request and keeps incoming values per offer") {
      for
        pointCalls <- Ref.make(List.empty[PointCutoffKey])
        defaultCalls <- Ref.make(0)
        defaults <- Ref.make(CutoffDefaults(Map(ProductType.BNPL -> 11), Some(3)))
        cutoff <- service(key => pointCalls.update(key :: _).as(noPointRules),
          defaultCalls.update(_ + 1) *> defaults.get)
        first <- cutoff.resolve(context, Vector(offer("a", Some(9))))
        otherPoint = context.copy(pointId = Some("de72db2a-c75a-43a8-88e6-e57f95ba4689"))
        otherOffers = Vector(
          offer("b", Some(9)).copy(product = ProductType.POS),
          offer("c", None).copy(product = ProductType.RPK)
        )
        second <- cutoff.resolve(otherPoint, otherOffers)
        third <- cutoff.resolve(context.copy(pointId = None), Vector(offer("d", None)))
        keys <- pointCalls.get
        loads <- defaultCalls.get
        _ <- defaults.set(CutoffDefaults(Map.empty, Some(4)))
        refreshed <- cutoff.resolve(context.copy(pointId = None), Vector(offer("e", None)))
        finalLoads <- defaultCalls.get
      yield assertTrue(
        first.head.cutoffNpv.contains(BigDecimal(11)),
        second.map(_.cutoffNpv) == Vector(Some(BigDecimal(9)), Some(BigDecimal(3))),
        third.head.cutoffNpv.contains(BigDecimal(11)),
        keys.map(_.product).toSet == Set(ProductType.BNPL, ProductType.POS, ProductType.RPK),
        keys.map(_.point).distinct.size == 2,
        loads == 3,
        refreshed.head.cutoffNpv.contains(BigDecimal(4)),
        finalLoads == 4
      )
    },
    test("uses defaults even when the point lookup fails") {
      for
        cutoff <- service(_ => ZIO.fail(failure), ZIO.succeed(CutoffDefaults(Map(ProductType.BNPL -> 6), Some(3))))
        result <- cutoff.resolve(context, Vector(offer("a", Some(9))))
      yield assertTrue(result.head.cutoffNpv.contains(BigDecimal(6)))
    },
    test("uses incoming or emergency defaults on failure and recovers on the next request") {
      for
        calls <- Ref.make(0)
        result <- Ref.make[Either[DatabaseFailure, CutoffDefaults]](Left(failure))
        cutoff <- service(_ => ZIO.succeed(noPointRules), calls.update(_ + 1) *> result.get.flatMap(ZIO.fromEither(_)))
        first <- cutoff.resolve(context, Vector(offer("a", Some(9)), offer("b", None)))
        _ <- result.set(Right(CutoffDefaults(Map.empty, Some(3))))
        recovered <- cutoff.resolve(context, Vector(offer("c", None)))
        finalFetches <- calls.get
      yield assertTrue(
        first.map(_.cutoffNpv) == Vector(Some(BigDecimal(9)), Some(BigDecimal(7))),
        recovered.head.cutoffNpv.contains(BigDecimal(3)),
        finalFetches == 2
      )
    }
  )
