package abflow.decision.shadow

import abflow.decision.product.{ProductType, SelectedProduct, TermType}
import zio.json.*

private[decision] object ShadowResultJson:
  private given JsonEncoder[ProductType] = JsonEncoder.string.contramap(_.sqlName)
  private given JsonEncoder[TermType] = JsonEncoder.string.contramap(_.toString)
  given JsonEncoder[SelectedProduct] = DeriveJsonEncoder.gen
