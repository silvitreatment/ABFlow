package abflow.service

import abflow.domain.{ProductType, SelectedProduct, TermType}
import zio.json.*

private[service] object ShadowResultJson:
  private given JsonEncoder[ProductType] = JsonEncoder.string.contramap(_.sqlName)
  private given JsonEncoder[TermType] = JsonEncoder.string.contramap(_.toString)
  given JsonEncoder[SelectedProduct] = DeriveJsonEncoder.gen
