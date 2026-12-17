package abflow.decision

enum DecisionError(val message: String):
  case InvalidRequestId extends DecisionError("X-Request-Id must be a UUID")
  case MissingStrategyId extends DecisionError("strategyId must be nonempty")
  case TooManyOffers(limit: Int) extends DecisionError(s"At most $limit offers are accepted")
  case EmptyOfferId extends DecisionError("Every offer must have a nonempty offerId")
  case DuplicateOfferId extends DecisionError("offerId must be unique within the request")
  case RegistryUnavailable extends DecisionError("Strategy registry is temporarily unavailable")
