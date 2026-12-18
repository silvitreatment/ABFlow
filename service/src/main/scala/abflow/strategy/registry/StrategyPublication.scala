package abflow.strategy.registry

import sttp.tapir.Schema
import zio.json.*
import zio.json.ast.Json

import java.nio.charset.StandardCharsets.UTF_8

@jsonMemberNames(SnakeCase)
final case class PublicationScript(
    scriptType: String,
    scriptFile: String,
    scriptSql: String,
    executionOrder: Int,
    enabled: Boolean
) derives JsonCodec, Schema

@jsonMemberNames(SnakeCase)
final case class StrategyBundle(
    id: String,
    version: Int,
    name: String,
    description: Option[String],
    dcoKeys: List[String],
    scripts: List[PublicationScript]
) derives JsonCodec, Schema

final case class PublicationFilter(field: String, operator: String, value: String, termType: Option[String])
    derives JsonCodec, Schema

final case class StrategyPublication(
    bundle: StrategyBundle,
    fixtures: String,
    offerFilters: List[PublicationFilter]
) derives JsonCodec, Schema:
  def valid: Boolean =
    val files = bundle.scripts.map(script => (script.scriptFile, script.scriptType, script.executionOrder)).toSet
    val required = Set(
      ("is_applicable.sql", "IS_APPLICABLE", 0),
      ("product_selection.sql", "PRODUCT_SELECTION", 0),
      ("offer_processing.sql", "OFFER_PROCESSING", 0)
    )
    val expected = if offerFilters.isEmpty then required
      else required + (("offer_filters.sql", "OFFER_PROCESSING", 1))
    bundle.id.matches("[A-Za-z0-9._-]{1,100}") && bundle.id != "fallback" &&
    bundle.version > 0 && bundle.name.trim.nonEmpty && bundle.name.length <= 200 &&
    bundle.dcoKeys.isEmpty &&
    files == expected && bundle.scripts.size == expected.size &&
    bundle.scripts.forall(script =>
      script.enabled && script.scriptSql.trim.nonEmpty && script.scriptSql.getBytes(UTF_8).length <= 256 * 1024
    ) &&
    fixtures.fromJson[Json.Arr].exists(_.elements.nonEmpty)

  def editorData: String =
    StrategyEditorData(fixtures, offerFilters).toJson

private final case class StrategyEditorData(fixtures: String, offerFilters: List[PublicationFilter])
    derives JsonEncoder
