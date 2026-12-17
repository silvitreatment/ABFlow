package abflow.decision.product

enum ProductType:
  case BNPL, POS, RPK, BNPL_BROKER, POS_BROKER, CREDIT_CARD

  def sqlName: String = toString
