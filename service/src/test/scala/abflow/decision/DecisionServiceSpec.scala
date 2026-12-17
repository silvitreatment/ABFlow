package abflow.decision

import abflow.cutoff.CutoffService
import abflow.dco.{DcoConfig, DcoStubImpl}
import abflow.decision.offer.{Offer, OfferDecision}
import abflow.decision.processing.Processing
import abflow.decision.product.{ProductType, SelectedProduct}
import abflow.decision.request.{Dolyame, RequestContext}
import abflow.decision.shadow.{ShadowConfig, ShadowJobsDaemon}
import abflow.strategy.{ScriptType, Strategy, StrategyMode, StrategyRef, StrategyScript}
import abflow.strategy.execution.{StrategyRequest, StrategyExecutionRepository, StrategySession}
import abflow.strategy.registry.{StrategyRegistry, StrategySnapshot, StrategySnapshotUnavailable}
import zio.*
import zio.test.*

import java.time.OffsetDateTime
import java.util.UUID

object DecisionServiceSpec extends ZIOSpecDefault:
  private val requestId = UUID.fromString("6c9325c0-6c8c-439b-9baa-c6c3e9a84551")
  private val context = RequestContext(Some(BigDecimal(100)), Some(Dolyame(None, None)), None, None, None,
    None, None, Vector(ProductType.BNPL, ProductType.POS), None, Map.empty, None, None)

  private def strategy(id: String, date: String, sql: String, mode: StrategyMode = StrategyMode.Enabled): Strategy =
    val createdAt = OffsetDateTime.parse(date)
    Strategy(StrategyRef(id, 1), mode, Vector.empty, Vector(
      StrategyScript(ScriptType.IS_APPLICABLE, "applicable.sql", createdAt, 0, sql),
      StrategyScript(ScriptType.PRODUCT_SELECTION, "products.sql", createdAt, 0, "products"),
      StrategyScript(ScriptType.OFFER_PROCESSING, "offers.sql", createdAt, 0, "offers")
    ))

  private val older = "2026-01-01T00:00:00Z"
  private val newer = "2026-02-01T00:00:00Z"
  private val executor = new StrategyExecutionRepository:
    def run[A](request: StrategyRequest)(evaluate: StrategySession => Task[A]): Task[A] =
      evaluate(new StrategySession:
        def isApplicable(script: StrategyScript): Task[Boolean] =
          if script.sql == "bad" then ZIO.fail(new IllegalStateException("fixture failure"))
          else ZIO.succeed(script.sql == "true")
        def selectProducts(script: StrategyScript, maxRows: Int): Task[Vector[SelectedProduct]] =
          ZIO.succeed(Vector(SelectedProduct(ProductType.BNPL)))
        def processOffers(script: StrategyScript, maxRows: Int): Task[Vector[OfferDecision]] =
          ZIO.fail(new IllegalStateException("fixture failure"))
        def updateOffers(decisions: Vector[OfferDecision]): Task[Unit] = ZIO.unit
      )

  private def service(strategies: Option[Vector[Strategy]]): ZIO[Scope, Nothing, DecisionService] =
    val registry = new StrategyRegistry:
      def current = ZIO.fromOption(strategies.map(StrategySnapshot.apply)).orElseFail(StrategySnapshotUnavailable)
    ZLayer.make[DecisionService](
      DecisionServiceImpl.layer,
      ZLayer.succeed[StrategyRegistry](registry),
      ZLayer.succeed[StrategyExecutionRepository](executor),
      DcoStubImpl.layer,
      ZLayer.succeed(DcoConfig("", 0)),
      ZLayer.succeed[CutoffService](new CutoffService:
        def resolve(context: RequestContext, offers: Vector[Offer]): UIO[Vector[Offer]] = ZIO.succeed(offers)
      ),
      ShadowJobsDaemon.layer,
      ZLayer.succeed(ShadowConfig(queueCapacity = 4, workers = 1)),
      ZLayer.succeed(DecisionConfig(5.seconds, maxOffers = 1000, maxProductRows = 1000))
    ).build.map(_.get[DecisionService])

  def spec = suite("DecisionService")(
    test("chooses the earliest applicable enabled predicate across strategies") {
      val candidates = Vector(strategy("a", newer, "true"), strategy("z", older, "true"),
        strategy("shadow", older, "true", StrategyMode.Shadow))
      for
        decision <- service(Some(candidates))
        result <- decision.select(context, requestId)
      yield assertTrue(result.strategy.id == "z", result.products.map(_.productType) == Vector(ProductType.BNPL))
    },
    test("continues after a SQL error and an inapplicable predicate") {
      val candidates = Vector(strategy("a", older, "bad"), strategy("b", older, "false"),
        strategy("c", newer, "true"))
      for
        decision <- service(Some(candidates))
        result <- decision.select(context, requestId)
      yield assertTrue(result.strategy.id == "c")
    },
    test("returns the caller's product filter while the registry is unavailable") {
      for
        decision <- service(None)
        result <- decision.select(context, requestId)
      yield assertTrue(result.strategy == DecisionService.Fallback, result.products.map(_.productType) == context.products)
    },
    test("leaves offers untouched when execution fails or the strategy is missing") {
      val candidate = strategy("enabled", older, "true")
      for
        decision <- service(Some(Vector(candidate)))
        failed <- decision.process(candidate.ref.id, context, requestId, Vector.empty)
        missing <- decision.process("missing", context, requestId, Vector.empty)
      yield assertTrue(failed == Processing(DecisionService.Fallback, Map.empty), missing == failed)
    }
  )
