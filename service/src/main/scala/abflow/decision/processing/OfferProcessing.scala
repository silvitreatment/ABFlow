package abflow.decision.processing

import abflow.decision.offer.{Offer, OfferDecision, OfferStatus}
import abflow.strategy.{ScriptType, Strategy}
import abflow.strategy.execution.{StrategyScriptError, StrategySession}
import zio.*

private[decision] object OfferProcessing:
  def evaluate(session: StrategySession, strategy: Strategy, offers: Vector[Offer]): Task[Processing] =
    val offerIds = offers.map(_.id).toSet
    val scripts = strategy.scripts.filter(_.kind == ScriptType.OFFER_PROCESSING)
    ZIO.foldLeft(scripts)(Map.empty[String, OfferDecision]) { (decisions, script) =>
      for
        changes <- session.processOffers(script, offers.size)
        _ <- ZIO.foreachDiscard(changes) { change =>
          ZIO.fail(StrategyScriptError(script, "unknown offer ID")).unless(offerIds(change.offerId)) *>
            ZIO.fail(StrategyScriptError(script, "reject_reason requires REJ status"))
              .when(change.rejectReason.nonEmpty && !change.status.contains(OfferStatus.REJ))
        }
        _ <- ZIO.fail(StrategyScriptError(script, "duplicate offer IDs")).when(changes.map(_.offerId).distinct.size != changes.size)
        _ <- session.updateOffers(changes)
      yield decisions ++ changes.map(change => change.offerId -> change)
    }.map(Processing(strategy.ref, _))
