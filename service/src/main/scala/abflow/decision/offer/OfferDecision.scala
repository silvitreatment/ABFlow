package abflow.decision.offer

enum OfferStatus:
  case AGR, REJ

final case class OfferDecision(
    offerId: String,
    status: Option[OfferStatus],
    order: Option[Int],
    rejectReason: Option[String]
)
