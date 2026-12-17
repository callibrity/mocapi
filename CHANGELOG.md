# Changelog

All notable changes to this project are documented in this file. The format is based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.4.0] - 2026-12-17

### Fixed

- **Spring Boot 4.1 compatibility.** Boot 4.1 relocated
  `OAuth2ResourceServerAutoConfiguration` (the `servlet` package segment
  was dropped), which silently disabled `mocapi-oauth2`'s
  auto-configuration ordering on 4.1 apps — name-based ordering
  references to absent classes are no-ops, so nothing crashed, the
  OAuth2 auto-configuration simply mis-ordered. The reference now names
  both the 4.0 and 4.1 locations (absent names are ignored, so one
  artifact orders correctly on either line), a new
  `BootOrderingReferenceIntegrityTest` fails the build loudly if Spring
  Boot ever moves a referenced class again, and CI gained a `boot-next`
  leg running the full reactor against the newest Boot minor. Baseline
  unchanged (Spring Boot 4.0 line, now built against 4.0.7).
- **Tool input schemas keep `$defs`.** When a type appeared more than once
  in a tool's parameters (two `Money` fields, or a `Money` used by two
  parameters), the generated input schema referenced `#/$defs/Money`
  but dropped the `$defs` block, leaving dangling `$ref`s. Both the
  record-parameter and the per-parameter paths now emit `$defs`, using
  one schema builder across all parameters. Generic collection
  parameters such as `List<Item>` now describe their element type.
- **Generic tool parameters bind to their declared type.** A `List<Item>`
  or `@McpToolParams Box<Item>` parameter received `LinkedHashMap`s
  instead of `Item`s and failed with a `ClassCastException`. Arguments are
  now deserialized into the parameter's full generic type.

### Changed

- **methodical 0.10.0 → 0.14.0, ripcurl 2.12.0 → 2.13.0** (Specular
  0.6.0). Both carry the generic-type binding fix upstream.
- **Maven wrapper.** The build now ships `./mvnw` (Maven 3.10.0).

### Documentation

- **Docs site.** The guides, design docs and ADRs are published to
  GitHub Pages with MkDocs Material.

## [1.3.0] - 2026-08-04

### Added

- **Substrate-backed TaskStore (`mocapi-tasks-substrate`)** — a
  distributed, durable `TaskStore` for the MCP Tasks extension, backed
  by [Substrate](https://github.com/jwcarman/substrate) `Atom`s (token
  compare-and-set) across any of Substrate's nine backends
  ([ADR-0040](docs/adr/0040-substrate-taskstore-adapter.md)). Add the
  module, a Substrate backend, and `codec-jackson` to your app and it
  activates automatically once an `AtomFactory` bean exists, backing
  off the `InMemoryTaskStore` default with no other code changes.
  Configurable backend key prefix via
  `mocapi.tasks.substrate.key-prefix` (default `mocapi:tasks:`).
  Verified with the same `TaskStoreContractTest` TCK
  `InMemoryTaskStore` is held to (in-memory Atom SPI + real Redis via
  Testcontainers), a full autoconfiguration-chain proof test, and
  end-to-end lifecycle runs — including a mid-task elicitation task
  through `working → input_required → tasks/update → completed` — on
  both a live JVM and a genuine GraalVM native image. See the
  [Tasks guide](docs/guides/tasks.md#using-a-distributed-taskstore-substrate).
  The Substrate baseline is 0.8.1, which ships the upstream fix for the
  codec/substrate auto-configuration ordering bug this work surfaced;
  mocapi's `SubstrateOrderingAutoConfiguration` shim is retained as
  defense-in-depth for applications pinned to Substrate 0.8.0. A runnable
  Redis-backed example (`examples/tasks-redis`) demonstrates
  kill-and-resume: Spring Boot's Docker Compose support starts Redis,
  the app is killed at `input_required`, and after a restart the
  elicitation answer resumes the task via MRTR replay through the store.

### Fixed

- **`PrimitiveSchemaDefinition` deserialization routing
  (`mocapi-model`).** The sealed elicitation-schema hierarchy had no
  deserialization routing at all, breaking `tasks/get` with `-32603`
  for any task whose `inputRequests` held a pending elicitation's
  `requestedSchema`, through any serializing `TaskStore`.
  `PrimitiveSchemaDefinitionDeserializer` now
  shape-sniffs the wire payload to route to the correct one of the
  eight leaf types per `docs/plans/2026-07-28-schema.ts`, including the
  documented `LegacyTitledEnumSchema`(no `enumNames`)-vs-
  `UntitledSingleSelectEnumSchema` wire ambiguity, resolved toward the
  non-deprecated variant. Wire serialization is unchanged; the released
  1.2.0 wire path was not affected, since `RequestStateCodec` only ever
  carries response ledgers, never schema definitions.
- **`InMemoryTaskStore` now serializes records (`mocapi-tasks`).**
  Records are held as JSON strings and round-tripped on every
  read/write instead of as live object graphs, giving the shipped
  default the same serialization coverage as every external store
  (closing the blind spot the fix above hid behind) and removing an
  aliasing hazard where a caller could mutate a returned record's
  `JsonNode` and corrupt stored state. The sweeper is hardened against
  a malformed stored entry (logged and skipped, rather than killing the
  sweeper thread). Public constructors are unchanged.

## [1.2.0] - 2026-08-03

### Added

- **MCP Tasks extension (`mocapi-tasks`)** — a task-eligible tool gets a
  single annotation, `@McpTask`, added to an otherwise-ordinary
  `@McpTool` method ([ADR-0037](docs/adr/0037-mcp-tasks-extension.md),
  [ADR-0038](docs/adr/0038-server-seams-for-extensions.md)). For a
  client that declares the `tasks` capability, the tool runs as a
  polled background task (`tasks/get`/`tasks/update`/`tasks/cancel`);
  for a non-capable client it degrades transparently to synchronous
  execution, unless `@McpTask(required = true)`, which instead rejects
  with `-32021`. Progress emitters route to the task's `statusMessage`
  instead of `notifications/progress`, and mid-task elicitation resumes
  via MRTR replay through the store rather than a parked thread. Ships
  a `TaskStore` SPI with an `InMemoryTaskStore` default (logs a
  prominent WARN — process-local, not multi-node safe) and a
  `TaskStoreContractTest` test-jar so external implementations can
  prove themselves against the same bar. New `mocapi.tasks.*`
  configuration properties (`default-ttl`, `default-poll-interval`).
  Guards re-run under a fresh `ContextSnapshot` on every execution, so
  authorization has full parity between synchronous and task mode. See
  the [Tasks guide](docs/guides/tasks.md). Verified against
  `@modelcontextprotocol/conformance@0.2.0-alpha.10`'s tasks
  scenarios: 33 passed / 2 waived (both documented v1-scope
  limitations — see ADR-0037).
- **`examples/tasks`** — a runnable MCP Tasks demo app exercising
  `mocapi-tasks`: progress polling, mid-task elicitation, and the
  `required = true` degrade-to-rejection path. See
  [`examples/tasks/README.md`](examples/tasks/README.md).
- **`${...}` placeholder resolution extended to `mocapi-apps` and
  `mocapi-spring-security-guards`.** `@McpUi` (`value`, `resource`,
  `visibility`), `@McpAppResource` (`csp` domain lists, `sandbox`), and
  `@RequiresScope`/`@RequiresRole` (`value`, per element) now resolve
  `${...}`/`#{...}` through the same `mcpAnnotationValueResolver`
  convention already used by `@McpTool`/`@McpPrompt`/`@McpResource`/
  `@McpResourceTemplate`/`@McpTask`. New `mocapi.apps.csp.connect` /
  `.resource` / `.frame` / `.base-uri` / `mocapi.apps.sandbox`
  configuration properties supply a server-wide CSP/sandbox default,
  applied per CSP domain list when a `@McpAppResource`'s corresponding
  attribute is left empty. See
  [Externalizing Metadata](docs/guides/externalizing-metadata.md) and
  [Apps](docs/guides/apps.md#csp-sandbox-defaults-and-the-mocapiapps-properties).
- **`_meta` on `Prompt` and `ResourceTemplate`.** Both 1.0.0-vintage
  `mocapi-model` records gain an optional `_meta` field and a `withMeta`
  convenience method, matching the shape already carried by `Tool` and
  `Resource` ([ADR-0034](docs/adr/0034-descriptor-meta-and-customizer-seams.md),
  extended by [ADR-0039](docs/adr/0039-extension-seam-taxonomy-and-dispatch-interception.md)).
  This closes a base-protocol fidelity gap — the 2026-07-28 schema
  declares `_meta` on both interfaces — and is purely additive: the field
  is `NON_NULL`-included, so it is absent from the wire unless a
  customizer sets it, and the pre-existing 4/5-arg canonical constructors
  are preserved as back-compat overloads alongside the new 5/6-arg
  canonical constructors.
- **`ClientCapabilities.hasExtension(String)`** — a convenience predicate
  for checking whether a client declared a given extension capability id.

### Changed

- **Internal extension SPIs reshaped** — a taxonomy pass over every mocapi
  extension seam ([ADR-0039](docs/adr/0039-extension-seam-taxonomy-and-dispatch-interception.md),
  amending [ADR-0034](docs/adr/0034-descriptor-meta-and-customizer-seams.md)
  and [ADR-0038](docs/adr/0038-server-seams-for-extensions.md)). Every
  seam is now named for one of five contracts (`*Contributor`,
  `*Customizer`, `*Interceptor`, `*Store`/`*Source`/`*Strategy`, `*Sink`)
  documented in the new [Extending mocapi guide](docs/guides/extending-mocapi.md).
  This is mostly unreleased/1.1.0-vintage-type churn — no 1.0.0 public API
  was renamed or removed — but two 1.0.0-vintage `mocapi-model` records
  did gain wire-visible fields as part of the pass: see the `_meta` entry
  above for `Prompt`/`ResourceTemplate`, and the `withMeta` entry below
  for `Tool`/`Resource`.

  | Old name | New name / replacement |
  |---|---|
  | `ToolCallDispatchCustomizer` (`Optional<Object> dispatch(handler, params)`) | `McpDispatchInterceptor<H, P>` (`Object intercept(handler, params, proceed)`) — generalized to `tools/call` + `prompts/get` + `resources/read`, assembled per-service by `DispatchChains` |
  | `ToolDescriptorCustomizer` | deleted — use `CallToolHandlerCustomizer` + `CallToolHandlerConfig.descriptor(Tool)` |
  | `ResourceDescriptorCustomizer` | deleted — use `ReadResourceHandlerCustomizer` + `ReadResourceHandlerConfig.descriptor(Resource)` |
  | `McpRoutedParamContributor` | `RoutedParamContributor` (package unchanged: `com.callibrity.mocapi.server.routing`) |
  | `mocapi-apps`'s `AppsToolDescriptorCustomizer` | `AppsToolUiMetaCustomizer` (`CallToolHandlerCustomizer`) |
  | `mocapi-apps`'s `AppsResourceDescriptorCustomizer` | `AppsResourceUiMetaCustomizer` (`ReadResourceHandlerCustomizer`) |
  | `McpToolsService implements ToolCallReplayInvoker` | `ToolInvocationCore implements ToolCallReplayInvoker`; `McpToolsService` delegates its sync path to the same core (closes a bean-graph cycle; the `ObjectProvider<McpToolsService>` workaround in `MocapiTasksAutoConfiguration` is removed) |
  | `ToolCallReplayInvoker.Outcome` (nested sealed `Completed`/`InputRequired`) | `com.callibrity.mocapi.server.mrtr.ReplayOutcome<R, Q>` (generic, shared with `ReplayExecutor`) |
  | `ToolCallReplayInvoker.invoke(..., progressOverride, ...)` | same method, parameter renamed `progress` |

- **`ToolInvocationCore`'s logger category.** Tool-invocation warnings
  (unhandled exceptions, invalid `McpToolException` structured-content
  shape) now log under `com.callibrity.mocapi.server.tools.ToolInvocationCore`
  instead of `McpToolsService` — update any log-category-based filters or
  alert rules.
- **Handler-build customizer side effects now run even when a deployment
  overrides `McpToolsService`.** Because handler construction (including
  every registered `*HandlerCustomizer`) moved to the shared
  `ToolInvocationCore`/`CallToolHandlerRegistry` path, a deployment that
  previously supplied its own `McpToolsService` bean to skip customizer
  side effects no longer does so implicitly — customizers now run
  unconditionally as part of handler construction.
- Task-mode calls (`@McpTask`) now get synchronous guard parity with
  sync-mode calls: `TaskToolCallDispatcher` evaluates the handler's
  guards before minting a task record, so a denied capable client gets
  the same immediate `-32010 Forbidden` a synchronous call would, instead
  of a `taskId` whose task later fails asynchronously.

### Fixed

- **Native-image reflection gap in `mocapi-tasks` and `mocapi-apps`.** Their wire
  records (`CreateTaskResult`, `GetTaskResult`, etc.; `McpUiToolMeta`,
  `UiResourceMeta`, `McpUiResourceCsp`) are now registered for GraalVM
  native-image via module-owned `RuntimeHintsRegistrar`s
  (`TasksRuntimeHints`, `AppsRuntimeHints`), so a task-shaped `tools/call`
  response no longer throws `UnsupportedFeatureError` under `native-image`.
- **Native-image resource-inclusion gap in `mocapi-apps`.** A distinct gap from
  the reflection one above: `@McpUi(resource = ...)` classpath bundles were
  never registered as a GraalVM resource-inclusion hint, so `AppUiResourceContributor`
  threw `FileNotFoundException` reading a bundle that was genuinely on the
  classpath, crashing native boot. The new `AppsResourceAotProcessor`
  (`BeanRegistrationAotProcessor`) registers a `RuntimeHints.resources()`
  pattern for every `@McpUi(resource = ...)` bundle it finds.
- **`withMeta` on `Tool` and `Resource` now deep-copies its input.**
  Both released-1.1.0 methods take a defensive `deepCopy()` of the
  `ObjectNode` passed in, so a caller mutating the node after calling
  `withMeta` can no longer reach back into the published descriptor.
  `Prompt.withMeta`/`ResourceTemplate.withMeta` (new this release, see
  Added above) ship with the same protection from the start.

## [1.1.0] - 2026-08-01

### Added

- **MCP Apps — server surface** (`mocapi-apps`). Implements the `io.modelcontextprotocol/ui` extension: `@McpAppResource` declares a `ui://` HTML resource (`text/html;profile=mcp-app`) and `@McpUi` links a tool to it, stamping `_meta.ui.resourceUri` + `visibility`. The `ui` capability and resource `_meta.ui` (CSP/sandbox) are emitted automatically, and `McpUiReferenceValidator` fails startup fast when a `@McpUi` points at an undeclared resource. mocapi implements the server half only — the in-iframe JS belongs to the host and the official ext-apps SDK ([ADR-0033](docs/adr/0033-mcp-apps-module-and-ui-capability.md), [ADR-0034](docs/adr/0034-descriptor-meta-and-customizer-seams.md)). Apps was declined for 1.0.0 (see [ADR-0022](docs/adr/0022-2026-07-28-features-not-implemented.md)) and is now accepted-and-implemented.
- **`@McpUi(resource=…)` serve-mode.** Serve a `ui://` bundle from a fixed classpath/filesystem location with no resource method; mocapi contributes a public resource resolved once at startup and fails the boot on a missing bundle or the same URI served from two locations ([ADR-0036](docs/adr/0036-mcpui-serve-mode.md)).
- **Function-backed resource readers and a `ResourceContributor` SPI.** Resource handlers are built around a reader function, and `McpResourcesService` merges every `ResourceContributor` bean at construction (the `@McpResource` annotation scan is the primary contributor). A `@McpResource` **or `@McpResourceTemplate`** method may now return `String`/`CharSequence`, `byte[]`/`ByteBuffer`, or a Spring `Resource` (text vs. blob via a new `content` attribute), in addition to `ReadResourceResult` — a template's return is wrapped against the matched request URI ([ADR-0035](docs/adr/0035-resource-readers-and-contributor-seam.md)).
- **Shared extension seams.** A `ServerCapabilitiesCustomizer` SPI for contributing `server/discover` capabilities ([ADR-0031](docs/adr/0031-server-capabilities-customizer.md)), and meta-annotation-aware handler discovery so a composed annotation such as `@McpAppResource` registers through the standard scan ([ADR-0032](docs/adr/0032-meta-annotation-aware-handler-discovery.md)).
- **MCP Apps example** (`examples/apps`): a `get-time` tool linked to a React `ui://` UI, built by `frontend-maven-plugin` + Vite into a single self-contained bundle.
- **MCP Apps dev host** (`examples/dev-host`): a Vite/React/TypeScript host that speaks MCP `2026-07-28` (`server/discover` + the `_meta` envelope) and runs the ext-apps iframe/postMessage bridge with a two-origin sandbox, so a `ui://` bundle renders and calls back into server tools — no shipping host speaks `2026-07-28` yet. Includes a live request/response wire inspector.

## [1.0.0] - 2026-07-30

First stable release. Mocapi implements MCP protocol revision `2026-07-28`
exclusively, and from this release forward the public API follows semantic
versioning — breaking changes require a 2.x. Features deliberately not
implemented for 1.0 are enumerated with rationale in
[ADR-0022](docs/adr/0022-2026-07-28-features-not-implemented.md); notable
declines are tasks, MCP Apps, URL-mode elicitation, SEP-2243 custom parameter
headers ([ADR-0028](docs/adr/0028-decline-sep-2243-custom-parameter-headers.md)),
and interrupting an in-flight handler on client disconnect (the transport-level
MUST is honored — no further messages are sent for a cancelled request — but
the handler runs to completion).

### Added

- **`mocapi.oauth2.required-scopes` — resource-level scope enforcement**
  ([ADR-0029](docs/adr/0029-authorization-should-level-challenges.md)). An optional
  list of OAuth2 scopes a token must carry to reach the MCP endpoint at all. Empty
  by default, in which case the endpoint's rule stays `authenticated()` exactly as
  before. When set, all listed scopes are required (AND, matching `@RequiresScope`),
  and Spring Security emits the spec-shaped `403 insufficient_scope` bearer
  challenge (RFC 6750 §3.1) — the step-up breadcrumb the MCP authorization spec
  expects. Mocapi warns at startup if a required scope isn't also advertised in
  `mocapi.oauth2.scopes`, since clients discover scopes through the RFC 9728
  metadata document. **This replaces a recipe the authorization guide previously
  recommended but which could not work:** adding the rule from an
  `McpFilterChainCustomizer` either fails the context at startup (`anyRequest()`
  cannot be configured twice on the shared registry) or is silently never evaluated
  (first-match-wins ordering puts mocapi's rule first). `McpFilterChainCustomizer`
  is no longer the place for authorization rules; the endpoint's rule now has a
  single owner. Per-tool step-up remains deliberately declined — scope-gated
  handlers stay hidden and return `-32010` rather than naming the missing scope
  (ADR-0012).
- **`io.modelcontextprotocol/serverInfo` in every successful response's `_meta`**
  ([ADR-0026](docs/adr/0026-response-meta-serverinfo-injection.md)), adopting the
  2026-07-28 SHOULD. `DefaultMcpServer` stamps the configured `Implementation`
  after dispatch and before the transport send, so both Streamable HTTP and stdio
  get it; it merges into an existing `_meta` and never clobbers a key a handler
  already set. JSON-RPC errors and non-object results pass through untouched.
  Default-on, opt out with `mocapi.emit-server-info=false`. This is also the
  canonical seam for any future server-controlled `_meta` key.

### Changed

- **Clean-break rewrite for MCP 2026-07-28** ([ADR-0019](docs/adr/0019-clean-break-2026-07-28.md)).
  Mocapi now implements protocol revision `2026-07-28` exclusively. The
  stateful 2025-11-25 architecture is gone:
  - **Stateless core** ([ADR-0020](docs/adr/0020-stateless-request-model.md)):
    the `initialize` handshake, sessions, and `Mcp-Session-Id` are removed;
    every request carries protocol version, client info, and client
    capabilities in its `_meta` envelope; `server/discover` advertises
    versions and capabilities. Cross-call application state uses the spec's
    explicit-handle pattern.
  - **MRTR elicitation** ([ADR-0021](docs/adr/0021-mrtr-elicitation-replay.md)):
    `ctx.elicit(...)` now works by replay — the server returns
    `InputRequiredResult` with a self-contained AES-256-GCM `requestState`
    token and re-executes the handler when the client retries with answers.
    Code before a handler's last `elicit()` call runs once per round trip
    (see the [interactive tools guide](docs/guides/interactive-tools.md)).
    Configure via `mocapi.mrtr.secret` / `mocapi.mrtr.ttl`. The
    `requestState` binds to the authenticated principal via the new
    `McpPrincipalSource` SPI, so a token minted for one caller is rejected
    if replayed by another (the spec's MRTR replay-prevention guidance).
    `mocapi-oauth2` ships a `SecurityContextMcpPrincipalSource` (the Spring
    Security principal / JWT subject) that's wired automatically; the core
    default is unauthenticated, and a user-supplied `McpPrincipalSource`
    bean overrides both.
  - **POST-only Streamable HTTP** with required routing headers
    (`MCP-Protocol-Version`, `Mcp-Method`, `Mcp-Name`); mismatches return
    `-32020 HeaderMismatch`. The GET SSE stream and `Last-Event-ID`
    resumability are gone from the protocol.
  - **Cache directives**: list/read/discover results carry the required
    `ttlMs`/`cacheScope` fields, configurable via `mocapi.cache.list-ttl`,
    `mocapi.cache.read-ttl`, and `mocapi.cache.scope`; tool/prompt/resource
    listings are deterministically ordered.
  - **Error codes**: spec codes `-32021` (missing client capability),
    `-32022` (unsupported protocol version), and `-32020` (`HeaderMismatch`)
    adopted — the spec reserves `-32020`..`-32099` for spec-defined errors
    and leaves `-32000`..`-32019` implementation-defined; guard denials are a
    mocapi-private `-32010` ([ADR-0023](docs/adr/0023-guard-denial-code-relocation.md));
    resource-not-found is `-32602`.
- **Typed progress emitters and the `MrtrContext` super-interface**
  ([ADR-0025](docs/adr/0025-progress-emitters-and-mrtr-context.md)). Progress
  reporting moves from `McpToolContext.sendProgress(long, long)` to a family
  of stateful emitters obtained from the handler context —
  `doubleProgress(Double)`, `longProgress(Long)`, `countingProgress(Long)`
  (auto-increments by one per `emit`), and `percentProgress()` (a `0.0–1.0`
  fraction). Emitters expose the spec's full progress shape — floating-point
  `progress`/`total` and the human-readable `message` field — and enforce the
  spec's strictly-increasing rule, throwing `IllegalArgumentException`
  otherwise. The new `MrtrContext` (extending `McpElicitor` and the new
  `McpProgressSource`) is the shared base of `McpToolContext`,
  `McpPromptContext`, and `McpResourceContext`, so **prompt and resource
  handlers can now report progress** (and therefore stream over SSE), not just
  tools.
- **Tool structured output may now be any JSON value** (MCP 2026-07-28). A tool
  return type other than `void` / `CallToolResult` / `CharSequence` is mapped to
  `structuredContent` of whatever shape it serializes to — records/maps →
  object, `List`/array → array, primitives → scalar — and the derived
  `outputSchema` is advertised when a concrete type is derivable. Previously
  mocapi enforced the older spec's object-only rule and rejected array/scalar
  returns at registration; the model field was already widened to `JsonNode`,
  so this finishes that migration. `Optional<T>` remains rejected (its element
  type is erased — return the value directly or a `CallToolResult`).
- **Tools may return a single `ContentBlock` directly.** A return type of
  `ImageContent` / `AudioContent` / `ResourceLink` / `EmbeddedResource` /
  `TextContent` (or a `CompletionStage` of one) is wrapped as the sole item of
  the result's `content` — an ergonomic shortcut for returning one non-text
  content item without hand-building a `CallToolResult`.
- **Per-request SSE streams are now leak-proof.** The response stream is closed
  on every terminating path: a serialization failure for one message is logged
  and dropped without tearing down the stream; the terminal response always
  closes the stream even if writing it throws; and a handler exception thrown
  after the SSE response has committed now closes the committed stream instead
  of hanging. A configurable backstop async timeout (`mocapi.stream-timeout`,
  default 5 minutes) bounds a handler that hangs without ever sending its final
  response — previously such a stream had no timeout and held the connection
  indefinitely.
- **`McpFilterChainConfig` gained a fourth component**, `List<String> requiredScopes`,
  to carry the property above. Source-breaking only if you construct the record
  directly — which you would if you replaced the `mcpFilterChain` bean (it's
  `@ConditionalOnMissingBean(name = "mcpFilterChain")`). Pass `List.of()` for the
  previous behavior. No convenience overload was added deliberately: a second
  constructor on a properties-adjacent record muddies Spring Boot's constructor
  binding, and the record shape is better fixed before 1.0 freezes it.
- **Observability reshaped to the OpenTelemetry MCP semantic conventions**
  ([ADR-0030](docs/adr/0030-otel-mcp-semconv-alignment.md)). One semconv server
  span per request — observation `mcp.server.operation` (metric
  `mcp.server.operation.duration`), span name `{method} {target}` (e.g.
  `tools/call echo`), kind `SERVER`, remote-parented from the `_meta` W3C
  `traceparent` — carrying the MCP, GenAI, and JSON-RPC attribute families
  together (`mcp.method.name`, `mcp.protocol.version`, `gen_ai.tool.name`,
  `gen_ai.prompt.name`, `mcp.resource.uri`, `network.transport`,
  `jsonrpc.request.id`, `rpc.response.status_code`). `error.type` carries the
  JSON-RPC error code, and `tool_error` for a `CallToolResult` with
  `isError=true`. ripcurl's generic `jsonrpc.server` observation backs off
  automatically via its new replaceable `JsonRpcObservationCustomizer` seam
  (ripcurl 2.12.0, now the minimum); `mcp.handler.execution` remains as a
  slimmed, explicitly non-standard child measuring user-handler time (kind +
  target only). Removed:
  the `mcp.client.name` span attribute (not a convention; client identity stays
  in MDC) and the `McpObservationFilter` class. Dashboards keyed on
  `mcp.handler.execution.duration` or `jsonrpc.server.duration` should move to
  `mcp.server.operation.duration`.
- **Request `_meta.clientInfo` is now optional** (MCP 2026-07-28). A client may
  omit it, leaving `protocolVersion` and `clientCapabilities` as the only
  required envelope keys; `clientInfo` consumers across the server, audit,
  logging, and observability paths are null-safe accordingly.
- **`SubscriptionsListenResultMeta` renamed to
  `SubscriptionsListenResultMetaObject`**, tracking the `$defs` rename in the
  finalized 2026-07-28 schema. Property set and wire output are unchanged
  (`_meta.io.modelcontextprotocol/subscriptionId`).

### Fixed

- **An `Error` thrown during Streamable HTTP dispatch no longer strands the
  connection.** The virtual-thread dispatch body caught only `Exception`, so an
  `Error` escaping the handler path (e.g. a `NoSuchMethodError` from classpath
  skew) skipped `abort(...)`, left the response future forever incomplete, and
  held the request open until the servlet async timeout returned an HTML `503`.
  The transport now aborts promptly on `Error` too — a JSON-RPC error reply
  before the response shape commits, closing the committed SSE stream after —
  and then rethrows, so the `Error` stays fatal to the dispatch thread and
  still reaches the uncaught-exception handler rather than being laundered
  into a `-32603`. This closes the `Error`-shaped gap in the "leak-proof
  streams" hardening above, which only covered handler *exceptions*.

### Removed

- **`DRAFT-2026-v1` protocol alias** ([ADR-0027](docs/adr/0027-remove-draft-2026-v1-alias.md)).
  The release-candidate-window sentinel is gone now that the final 2026-07-28
  spec has shipped; `2026-07-28` is the sole accepted and advertised protocol
  version. Conformance now runs against `--spec-version 2026-07-28`.
- **`DiscoverResult.serverInfo`** — the spec dropped the top-level field, and
  server identity now travels exclusively in the response `_meta` envelope on
  every method, not just `server/discover`
  ([ADR-0026](docs/adr/0026-response-meta-serverinfo-injection.md)).
- `McpToolContext.sendProgress(long, long)` — superseded by the typed progress
  emitters above ([ADR-0025](docs/adr/0025-progress-emitters-and-mrtr-context.md)).
  Migrate `ctx.sendProgress(p, t)` to `ctx.longProgress(t).emit(p)`.
- `ctx.sample(...)` and `ctx.logger(...)` — the MCP Sampling and Logging
  features are deprecated by SEP-2577 and not carried into the rewrite
  ([ADR-0022](docs/adr/0022-2026-07-28-features-not-implemented.md));
  integrate with your LLM provider directly, and log to stderr or
  OpenTelemetry.
- The Substrate and Odyssey dependencies, the pluggable session-store
  backends, and the Redis/PostgreSQL/NATS examples — all session-era
  machinery with no role in a stateless server.

## [0.17.0] - 2026-05-07

### Changed

- **Tool input/output schemas now mark fields as required by default.**
  When a tool is declared with `@McpToolParams` on a record (or any
  Jackson-deserializable type), every component is now listed in the
  generated input schema's `required` array unless it is explicitly
  opted out. The same applies to record-shaped output schemas. The
  previous behavior emitted no `required` array at all for these
  shapes, which was misleading: tool authors writing
  `record HelloRequest(String firstName, String lastName)` clearly
  meant both fields to be required, but the schema told clients they
  were optional. The new policy mirrors the per-parameter path that
  has always been required-by-default.

  **Opt-outs (any one of these makes a field optional):**
  - declare the type as `Optional<T>`,
  - annotate with `@jakarta.annotation.Nullable`, or
  - annotate with `@io.swagger.v3.oas.annotations.media.Schema(requiredMode = NOT_REQUIRED)`.

  **Migration.** If you have a record component that was implicitly
  optional under the old behavior, switch its type to `Optional<T>`
  (the most idiomatic option), or add `@Nullable` /
  `@Schema(requiredMode = NOT_REQUIRED)`. Clients that were sending
  requests missing such fields will otherwise be rejected at schema
  validation time once you upgrade.

## [0.16.0] - 2026-05-07

### Changed

- **`DELETE /mcp` now returns `200 OK` instead of `204 No Content`.**
  The MCP Streamable HTTP spec only constrains the `405` "I refuse"
  case for client-initiated session termination; any 2xx is conformant.
  The official TypeScript SDK returns `200`, and at least one widely
  used client (the MCP Inspector's proxy) mishandles `204` because its
  underlying `fetch` implementation rejects the null-body status when
  the proxy attaches a non-null body. Switching to `200` matches the
  reference implementation and unblocks those clients without changing
  semantics — the body is still empty and `terminate()` still runs.

## [0.15.0] - 2026-05-07

### Added

- **Startup banner.** A new `MocapiStartupBanner` logs an ASCII-art
  `mocapi` block plus a one-shot summary of the running configuration
  when the application becomes ready — registered tool/prompt/resource
  counts, the active transport (with endpoint path), the session-store
  backend, OAuth2 state, and any observability modules. Discovery is
  bean-presence driven via runtime class lookup so the banner has no
  hard classpath dependency on optional starters; each line gracefully
  collapses to a sensible default when the backing module is absent.
  Gated by `mocapi.banner.enabled` (default `true`); set to `false` to
  suppress.

### Changed

- **Strict tool return-type contract (breaking).** `@McpTool` method
  return types are now checked at handler-build time and classified
  once into one of four permitted shapes; the old runtime type switch
  in `McpToolsService.toCallToolResult` is gone, and every handler
  carries a pre-selected `ResultMapper`. Permitted shapes (applied to
  the effective type after recursively peeling any number of
  `CompletionStage` layers): (1) `void`/`Void` → empty `CallToolResult`;
  (2) `CallToolResult` → passthrough, author owns the result; (3)
  `CharSequence` (including `String`) → single text content block, no
  structured content; (4) a record/POJO whose Jackson-derived schema is
  `type: "object"` with declared properties → advertised as
  `outputSchema`, serialized into `structuredContent`. Everything else
  (`List<T>`, `Map<K,V>`, primitives, arrays, `Optional<T>`,
  `JsonNode`/`ObjectNode`, raw/wildcard `CompletionStage`, empty
  records, …) fails to register with a message naming the offending
  type and suggesting a fix. Previously,
  non-object returns silently advertised a misleading `outputSchema`
  and/or shipped `structuredContent = null` in violation of the MCP
  spec; the new contract makes those mistakes impossible.

### Added

- **`CompletionStage<T>` / `CompletableFuture<T>` tool return types.**
  Mocapi awaits the future on an innermost
  `CompletionStageAwaitingInterceptor` and applies the same mapping
  rules to the awaited value. The interceptor loops, so any depth of
  nesting (`CompletionStage<CompletionStage<X>>` etc.) is unwrapped
  inside-out by a single instance. `CompletionException` is unwrapped
  so domain exceptions surface with their original type. Raw and
  wildcard `CompletionStage` declarations are rejected at registration
  (no concrete inner type to derive a schema from).
- **`CharSequence` return type shortcut.** Tools that want to return
  plain text can declare `String` (or any `CharSequence`) and mocapi
  produces a text-only `CallToolResult` — no need to hand-build a
  `CallToolResult` or invent a single-field record.
- **Public `ResultMapper` API.** `ResultMapper` is a sealed interface
  with four impls: `VoidResultMapper`, `PassthroughResultMapper`,
  `TextContentResultMapper`, `StructuredResultMapper`. Users building
  `CallToolHandler`s directly (outside the `@McpTool` auto-detection
  path) can select a mapper explicitly.
- **`McpToolException` for structured tool errors.** A new public
  exception type in `mocapi-api` lets tool authors signal execution
  failures that carry a structured payload and/or extra content blocks,
  not just a text message. Throwing it (or a subclass) produces a
  `CallToolResult` with `isError: true`, the exception message as the
  first text block, `getAdditionalContent()` blocks appended after it,
  and `getStructuredContent()` serialized into `structuredContent` (the
  payload must serialize to a JSON object per MCP spec). Handled
  identically when thrown synchronously or from a failed
  `CompletionStage`. Authors are encouraged to subclass for reusable,
  domain-specific error shapes; mocapi catches the parent type. No
  "error code" field — per the MCP spec, tool-execution errors have no
  protocol-level code slot; put any code inside `structuredContent`.

## [0.14.0] - 2026-04-22

### Added

- **Opt-in output schema validation for tool calls.** A new
  `mocapi.tools.validate-output` property (default `false`) installs an
  `OutputSchemaValidatingInterceptor` next to the existing input
  validator on every tool handler. When on, each tool's return value is
  validated against its derived output schema and a mismatch fails
  loudly with JSON-RPC `-32603`, surfacing schema/reality drift at test
  time instead of as an opaque gateway 500 in production. The
  interceptor switches on the result shape: `CallToolResult` validates
  `structuredContent` (skipped when null), `JsonNode` validates
  directly, `null` is skipped, anything else is serialized via
  `valueToTree` and validated. Flip it on in `@SpringBootTest` runs to
  catch drift before clients do.

### Changed

- **`mocapi-server` tests aligned to `draft_2020_12`.** Production has
  defaulted `mocapi.tools.schema-version` to `draft_2020_12` for a
  while, but three `mocapi-server` tests were still instantiating
  `DefaultMethodSchemaGenerator` with `SchemaVersion.DRAFT_7`. Flipping
  them to match the production default is a correctness fix, not
  cosmetic — and it also cut `mocapi-server`'s test-suite wall time
  from ~15.7s to ~5.7s.

### Documentation

- **Removed two obsolete example ITs** (`PostgresqlStarterAutoConfigurationIT`,
  `RedisStarterAutoConfigurationIT`) that spun up Testcontainers only
  to verify Substrate's own Postgres/Redis auto-configurations. They
  didn't exercise a single mocapi type and referred to mocapi-specific
  "starters" that no longer exist. Saves ~22s of Docker per CI run.

## [0.13.0] - 2026-04-21

### Added

- **Handler introspection on `/actuator/mcp`.** Each tool / prompt /
  resource / resource-template entry now carries a `handler` block with
  `kind`, `declaringClassName`, `methodName`, and `interceptors` — the
  outer-to-inner `toString` sequence of every interceptor wrapping the
  reflective call. Reading the list top-to-bottom reconstructs the
  stratum chain on that handler. Backed by a new public
  `HandlerDescriptor` record and a `describe()` method on each handler
  type. Counts and lists are now **unfiltered** — the actuator endpoint
  reflects every registered handler regardless of per-caller guard
  visibility, matching the operator-view intent (filtering still applies
  to the MCP-protocol `tools/list` etc.).
- **Interceptor strata API.** Each `*HandlerConfig` gains five typed
  add methods — `correlationInterceptor`, `observationInterceptor`,
  `auditInterceptor`, `validationInterceptor`, `invocationInterceptor` —
  and the handler builder assembles the chain in a stable outer-to-inner
  order: CORRELATION → OBSERVATION → AUDIT → AUTHORIZATION (guards) →
  VALIDATION (JSON schema + semantic) → INVOCATION. Customizers declare
  intent instead of negotiating `@Order` numbers around a generic
  `interceptor(...)` bucket. See `docs/customizers.md`.
- **`toString()` on every mocapi interceptor and guard.** Rendered into
  the `/actuator/mcp` `interceptors` list. `McpMdcInterceptor` reads as
  "Stamps SLF4J MDC correlation keys for tool 'weather'",
  `GuardEvaluationInterceptor` as "Evaluates guards [RequiresScope(…)]
  and rejects denied calls with JSON-RPC -32003 Forbidden", etc.
- **`McpTokenStrategy` SPI** (`com.callibrity.mocapi.oauth2.token`). Abstracts
  the bearer-token validation mode applied to both mocapi-oauth2 security
  filter chains. Ships with `JwtMcpTokenStrategy` and
  `OpaqueTokenMcpTokenStrategy` built-ins, selected automatically by
  `@ConditionalOnBean` on `JwtDecoder` / `OpaqueTokenIntrospector`. Register
  a `@Primary McpTokenStrategy` bean to swap the validation mode wholesale.
- **Facet-based `McpMetadataCustomizer` baselines.** The five fields mocapi
  populates on the RFC 9728 metadata document are now each owned by a
  dedicated, independently-overridable bean: `ResourceMetadataCustomizer`,
  `AuthorizationServersMetadataCustomizer`, `ScopesSupportedMetadataCustomizer`,
  `ResourceNameMetadataCustomizer`, `ClaimsMetadataCustomizer`. Each
  baseline is gated by `@ConditionalOnMissingBean`, so registering a
  `@Primary` replacement takes over that facet entirely; registering an
  additional `McpMetadataCustomizer` with a later `@Order` composes on top.

### Changed

- **`mocapi-bom` re-exports `methodical-bom`.** Consumers that import
  `mocapi-bom` now automatically get the Methodical version mocapi was
  built against. Prevents transitive pins (e.g. ripcurl's) from forcing
  a stale `methodical-core` onto the classpath and causing
  `NoSuchMethodError` at runtime.
- **`McpLogger` interface compressed.** Two abstract methods
  (`isEnabled(LoggingLevel)` and `log(LoggingLevel, String)`) plus default
  per-level shortcuts (`info`, `warn`, `isDebugEnabled`, …). Implementers
  provide the two abstract methods and every SLF4J-shaped shortcut comes
  along for free.

### Breaking changes

- **`McpToolContext.log(...)` and `isEnabled(LoggingLevel)` removed.**
  Use `ctx.logger(name).info("...")` (or `.warn`, `.error`, etc.) in
  place of `ctx.log(LEVEL, "name", "msg")`, and
  `ctx.logger(name).isDebugEnabled()` in place of
  `ctx.isEnabled(LoggingLevel.DEBUG)`. The logger's `log(level, message)`
  is still available for dynamic-level call sites.
- **`McpToolContext.handlerName()` and `logger(String)` are now abstract.**
  The `"mcp"` / auto-constructed defaults are gone. Custom
  `McpToolContext` implementations (typically test doubles) must supply
  both. The runtime `DefaultMcpToolContext` continues to wire both
  correctly; real-world users are rarely affected.
- **`ContextMcpLogger` removed from `mocapi-api`.** The logger
  implementation is now `DefaultMcpLogger` in
  `com.callibrity.mocapi.server.tools` (mocapi-server). It holds the
  transport + object mapper directly instead of bouncing back through the
  context. `McpLogger` stays in `mocapi-api` as the SPI.
- **Per-handler `*HandlerConfig.interceptor(...)` removed.** Customizers
  that added a generic interceptor must pick a stratum — `correlationInterceptor`,
  `observationInterceptor`, `auditInterceptor`, `validationInterceptor`, or
  `invocationInterceptor` — according to the concern they represent. See
  `docs/customizers.md#strata` for the mapping.
- **`McpToolsService` / `McpPromptsService` / `McpResourcesService`
  accessor semantics.** `allDescriptors()` / `allResourceDescriptors()` /
  `allResourceTemplateDescriptors()` are now **unfiltered** (every
  registered handler's descriptor). Per-caller guard visibility is still
  applied, but only by the MCP-list endpoint methods themselves
  (`listTools`, `listPrompts`, `listResources`, `listResourceTemplates`),
  not by the accessors. The `visibilityFilter()` hook on
  `PaginatedService` is gone; subclasses pass a `Predicate<T>` to the new
  `paginate(Predicate, params, resultCtor)` overload.
- **mocapi-oauth2 filter chain split.** The single combined
  `SecurityFilterChain` is now two separate beans: `mcpMetadataFilterChain`
  (`@Order(HIGHEST_PRECEDENCE)`, matches
  `/.well-known/oauth-protected-resource`, `permitAll` per RFC 9728) and
  `mcpFilterChain` (`@Order(HIGHEST_PRECEDENCE + 10)`, matches
  `${mocapi.endpoint:/mcp}` + `/**`, `authenticated`). Users layering
  custom rules should pick the right chain's customizer SPI rather than
  declaring their own chain.
- **SPI renames.** Old names removed; users implementing these interfaces
  must update imports and references:
  - `OAuth2ProtectedResourceMetadataCustomizer` → `McpMetadataCustomizer`
    (also moved to `com.callibrity.mocapi.oauth2.metadata`)
  - `McpSecurityFilterChainCustomizer` → `McpFilterChainCustomizer`
  - `McpSecurityFilterChainBuilder` deleted — replaced by the static
    factories `McpFilterChains.createMcpMetadataFilterChain(http, config)`
    and `McpFilterChains.createMcpFilterChain(http, config)`. The
    `HttpSecurity` target is passed separately; audiences / issuer URI
    are now read by the metadata facet customizers directly from
    `OAuth2ResourceServerProperties` rather than being threaded through
    the builder.
- **New `McpFilterChainCustomizer` SPI for the MCP chain** and
  **`McpMetadataFilterChainCustomizer` SPI for the metadata chain**. The
  metadata-chain customizer is scoped to HTTP-layer concerns (CORS,
  headers, rate limiting) — its auth policy is frozen at `permitAll` by
  RFC 9728. Use the MCP-chain customizer for scope / role / CORS rules on
  `/mcp/**`.
- **`McpMetadataCustomizers.of(...)` helper removed.** The five facet
  customizers replace it; there is no longer a single helper that
  constructs the baseline list. Users who called this directly (rare —
  typically only the autoconfig did) should register the five facet
  beans individually or rely on the autoconfig's registrations.
- **Package split for `mocapi-oauth2`.** Token strategies moved to
  `com.callibrity.mocapi.oauth2.token`; metadata customizers moved to
  `com.callibrity.mocapi.oauth2.metadata`. The chain factory
  (`McpFilterChains`), config records, chain customizer SPIs, and
  properties stay in `com.callibrity.mocapi.oauth2`. Import paths change
  accordingly.

### Documentation

- `docs/customizers.md` rewritten around the stratum model; the old
  `@Order`-based ordering section replaced with the six strata
  (CORRELATION, OBSERVATION, AUDIT, AUTHORIZATION, VALIDATION,
  INVOCATION) and their add methods.
- `docs/actuator.md` snapshot JSON updated to show the `handler` block
  per handler; counts re-documented as unfiltered operator view.
- `docs/interactive-guide.md` logging section updated: `ctx.log(level,
  name, msg)` no longer exists — examples show `ctx.logger(name).info(...)`
  and `logger.log(level, message)` for dynamic-level call sites.
- `docs/handlers.md` / `docs/audit.md` / `docs/parameter-resolvers.md`
  cross-linked to the new stratum section.
- README toned down ("enterprise-grade" / "production-grade" /
  "batteries included" removed) to match actual project maturity; adds
  a pre-1.0 status note.

### Requirements

- Methodical 0.8.0 → 0.9.2 (adds `MethodInvoker.describe()` which
  `HandlerDescriptor` reads; default-method shape keeps `MethodInvoker`
  a functional interface, so existing lambda-based test code still
  compiles).

## [0.12.1] - 2026-04-20

### Fixed

- **`mocapi-otel` added to `mocapi-bom`.** The module was added to the reactor
  in 0.12.0 but missed in the BOM's `<dependencyManagement>` block, so users
  importing the BOM had to specify `<version>` explicitly on `mocapi-otel`.
  Now BOM-managed like every other published module. Pure BOM fix — no code
  changes from 0.12.0.

## [0.12.0] - 2026-04-20

### Added

- **Two-layer OpenTelemetry trace hierarchy with MCP / GenAI / JSON-RPC
  semantic conventions.** Traces now carry two nested spans per handler
  invocation:
  - **Outer `jsonrpc.server`** — emitted by ripcurl's new `ripcurl-o11y`
    module via a per-`@JsonRpcMethod` interceptor. Carries OpenTelemetry
    RPC / JSON-RPC semconv attrs: `rpc.system.name=jsonrpc`,
    `jsonrpc.protocol.version=2.0`, `jsonrpc.request.id` (from ripcurl's new
    `JsonRpcDispatcher.CURRENT_REQUEST` `ScopedValue`), `rpc.response.status_code`
    (`"OK"` on success, numeric JSON-RPC error code on failure), `error.type`.
    mocapi-o11y enriches each one via a new `McpObservationFilter` that adds
    `mcp.method.name`, `mcp.session.id`, `mcp.protocol.version` from the bound
    `McpSession` / request envelope.
  - **Inner `mcp.handler.execution`** — emitted by mocapi-o11y's new
    `McpHandlerObservationInterceptor` for every tool / prompt / resource /
    resource-template invocation. Carries `mcp.handler.kind` and the
    kind-specific GenAI / MCP attrs: `gen_ai.operation.name=execute_tool` +
    `gen_ai.tool.name` for tools; `gen_ai.prompt.name` for prompts;
    `mcp.resource.uri` for resources. Only fires for methods that route
    through a mocapi handler — dispatch-only methods (`tools/list`,
    `initialize`, notifications) emit only the outer span.

  Attributes align with the OTel MCP semconv
  (https://opentelemetry.io/docs/specs/semconv/gen-ai/mcp/) and JSON-RPC
  semconv (https://opentelemetry.io/docs/specs/semconv/rpc/json-rpc/).
  Known gaps: span kind is the default `INTERNAL` on both spans rather than
  `SERVER` (the ambient HTTP span already carries `SERVER` via Spring MVC);
  `tool_error` for `CallToolResult.isError=true` is not yet emitted.
- **`mocapi-otel` module.** Source-less dependency bundle pulling `mocapi-o11y`
  plus `spring-boot-starter-opentelemetry` (Spring Boot 4's OTel SDK +
  Micrometer Observation → OTel tracing bridge + autoconfig). Add this module
  plus the exporter for your target backend — `opentelemetry-exporter-otlp`
  for Jaeger / Tempo / Grafana, `spring-cloud-azure-starter-monitor` for
  Azure App Insights, Datadog, etc. — and traces flow end-to-end. No default
  properties are set: choices like `management.otlp.metrics.export.enabled`
  are backend-specific and left to the consumer. Same source-less pattern as
  `mocapi-jakarta-validation`. See [docs/otel.md](docs/otel.md).
- **`HandlerKind` enum** (`com.callibrity.mocapi.server.handler.HandlerKind`).
  Replaces the scattered string constants `"tool"` / `"prompt"` / `"resource"`
  / `"resource_template"` used across mocapi-audit, mocapi-logging, and
  mocapi-o11y as MDC values, metric labels, and span tag values. Lives in
  `mocapi-server` (not `mocapi-api`) since it's an internal classification
  consumed by cross-cutting feature modules, not something users writing
  `@McpTool` / `@McpPrompt` / `@McpResource` / `@McpResourceTemplate` reference
  in their code. Each enum value has a `tag()` method returning the stable
  string form.

### Changed

- **Feature modules are now self-sufficient.** Adding a `mocapi-*` feature
  module to a Spring Boot app is sufficient to activate the feature — no more
  "also add `spring-boot-starter-X`" footnotes. Specifically:
  - `mocapi-o11y` now transitively pulls `spring-boot-micrometer-observation`,
    so an `ObservationRegistry` bean is always present when mocapi-o11y is on
    the classpath (previously the autoconfig silently no-op'd unless the user
    separately added Actuator or a tracing starter).
  - `mocapi-actuator` now depends on `spring-boot-starter-actuator` (the
    starter) instead of just `spring-boot-actuator` (the library), so the
    `/actuator/mcp` endpoint actually serves over HTTP without additional
    wiring.
  - `mocapi-oauth2` drops its unused `spring-boot-starter-validation`
    dependency (`@Validated` on `MocapiOAuth2Properties` had no constraint
    annotations — dead weight).
- **`MocapiJakartaValidationAutoConfiguration` no longer declares a shared
  `JakartaValidationInterceptor` `@Bean`.** The interceptor is stateless; each
  per-handler customizer now takes `Validator` directly and constructs a
  local `JakartaValidationInterceptor` inline. One less bean in the context,
  nothing functionally changes.

### Breaking changes

- **mocapi-o11y / mocapi-audit / mocapi-logging interceptor constructors take
  `HandlerKind` instead of `String kind`.** Users constructing
  `McpHandlerObservationInterceptor`, `McpMdcInterceptor`, or
  `AuditLoggingInterceptor` directly (rare — normally attached via the
  per-kind customizer beans in the matching autoconfig) must pass a
  `HandlerKind` enum value (`HandlerKind.TOOL`, etc.) instead of the raw
  string. Emitted tag / MDC / audit-field string values are unchanged.
- **`McpObservationInterceptor` removed.** Replaced by the split
  `JsonRpcObservationInterceptor` in ripcurl-o11y (JSON-RPC layer) plus
  `McpHandlerObservationInterceptor` and `McpObservationFilter` in
  mocapi-o11y (MCP layer). Direct consumers (rare) migrate to the new
  types.
- **Old `HandlerKinds` holder class removed from `mocapi-api`.** Replaced by
  the `HandlerKind` enum in `mocapi-server`. No known user-facing callers
  since `HandlerKinds` was an internal helper.

### Requirements

- **ripcurl `2.11.0`.** Adds:
  - `JsonRpcDispatcher.CURRENT_REQUEST` `ScopedValue` bound by the dispatcher
    during each call / notification — makes the full envelope (method, id,
    version, params) readable from per-method interceptors and downstream
    code.
  - New `ripcurl-o11y` module with `JsonRpcObservationInterceptor` +
    `RipCurlObservationAutoConfiguration`. Emits `jsonrpc.server`
    observations carrying OTel JSON-RPC semconv attrs. Activates when
    Micrometer's `ObservationRegistry` is present on the classpath.
  mocapi-o11y's autoconfig now composes on top of ripcurl-o11y's observation:
  the outer JSON-RPC span comes from ripcurl, mocapi adds MCP-specific
  enrichment and the inner handler-layer span.

### Fixed

- **GraalVM native-image AOT failure caused by static-final SLF4J
  loggers.** Spring Boot AOT pulls `@AutoConfiguration`-annotated
  classes (and, transitively, classes their bean-factory methods
  return) into GraalVM's build-time class-initialization pass. The
  first `LoggerFactory.getLogger(...)` call inside any such class's
  `<clinit>` runs before Logback's `SLF4JServiceProvider` has been
  registered with Substrate's service-loader system, so SLF4J
  falls back to `NOP_FallbackServiceProvider` and caches that
  decision forever. The NOP instance then gets baked into the image
  heap, and GraalVM rejects it because its class is
  initialize-at-run-time. Converted every static-final Logger in
  main sources — both explicit `private static final Logger` fields
  and the ones Lombok generated via `@Slf4j` — to non-static
  instance fields (or removed entirely, for the SSE writer chain
  where the log lines were low-value trace noise on a hot path).
  Constructor execution happens at runtime after Logback is fully
  wired, so the NOP race no longer fires. Affects:
  `MocapiServer{Tools,Prompts,Resources}AutoConfiguration`,
  `MocapiAudit/Logging/O11y/JakartaValidation/SpringSecurityGuards`
  `AutoConfiguration`, `DefaultMcpServer`,
  `McpSessionService`, `McpPromptsService`, `McpResourcesService`,
  `McpToolsService`, `McpLifecycleService`, `StdioServer`,
  `StreamableHttpTransport`, `AuditLoggingInterceptor`, and the
  three streamable-HTTP message writers (`Direct`, `Sse`, `Closed`
  — the writers lose their loggers entirely).

## [0.11.0] - 2026-04-20

### Breaking changes

- **Bean-level `MethodInterceptor` autowiring removed from handler
  autoconfigs.** The three handler autoconfigs
  (`MocapiServerToolsAutoConfiguration`,
  `MocapiServerPromptsAutoConfiguration`,
  `MocapiServerResourcesAutoConfiguration`) no longer pick up bare
  `MethodInterceptor<? super X>` beans from the context and apply
  them to every handler of that kind. Interceptors now attach
  exclusively via the `*HandlerCustomizer` SPI. Migration: wrap
  each former `MethodInterceptor` bean in a customizer, e.g.
  `@Bean CallToolHandlerCustomizer c() { return cfg -> cfg.interceptor(new MyInterceptor()); }`.
  The same applies for `GetPromptHandlerCustomizer`,
  `ReadResourceHandlerCustomizer`, and
  `ReadResourceTemplateHandlerCustomizer`.
- **Artifact layout consolidated around `mocapi-autoconfigure`.**
  All feature-level `-spring-boot-starter` modules have been
  collapsed into a single `mocapi-autoconfigure` module containing
  every autoconfig (server, transports, OAuth2, logging,
  observability, Jakarta Validation, and the `/actuator/mcp`
  endpoint). Each autoconfig is `@ConditionalOnClass`-gated on a
  class from its feature code module, so users light up a feature
  by adding the feature module to their classpath — no
  mocapi-specific starter name to remember. Old-to-new artifact
  mapping:

  | Old artifact | New artifact |
  |---|---|
  | `mocapi-oauth2-spring-boot-starter` | `mocapi-oauth2` |
  | `mocapi-jakarta-validation-spring-boot-starter` | `mocapi-jakarta-validation` |
  | `mocapi-logging-spring-boot-starter` | `mocapi-logging` |
  | `mocapi-o11y-spring-boot-starter` | `mocapi-o11y` |
  | `mocapi-actuator-spring-boot-starter` | `mocapi-actuator` (pair with `spring-boot-starter-actuator` to activate `MocapiActuatorAutoConfiguration` in `mocapi-autoconfigure`) |

  The two transport starters
  (`mocapi-streamable-http-spring-boot-starter`,
  `mocapi-stdio-spring-boot-starter`) remain user-facing and now
  pull in `mocapi-autoconfigure` + their transport module.
  `mocapi-jakarta-validation` is a new code module bundling the
  same runtime deps the old starter packaged (no source of its own).
  This is pre-1.0 — no compat shims. Migration is a one-line
  artifactId rename in each consumer pom.

### Changed

- **`mocapi-actuator` extracted from `mocapi-autoconfigure`.** The
  actuator endpoint code (`McpActuatorEndpoint`, `McpActuatorSnapshot`,
  `McpActuatorSnapshots`) now lives in its own `mocapi-actuator` module
  — matching the pattern used by every other feature (`mocapi-oauth2`,
  `mocapi-logging`, `mocapi-o11y`, `mocapi-jakarta-validation`):
  feature code in a dedicated module, feature autoconfig in
  `mocapi-autoconfigure`. Activation is unchanged in spirit but now
  requires both `mocapi-actuator` and `spring-boot-starter-actuator`
  on the classpath. Side benefit: consumers who want only the
  snapshot-building machinery for a custom admin endpoint can depend
  on `mocapi-actuator` without pulling in the autoconfig.

### Added

- **`mocapi-audit` module — structured audit logging for every
  handler invocation.** Drop in `mocapi-audit` and every MCP tool /
  prompt / resource / resource-template call emits one INFO event
  on the `mocapi.audit` SLF4J logger carrying caller identity,
  session id, handler kind/name, outcome
  (`success`/`forbidden`/`invalid_params`/`error`), duration, and
  (opt-in via `mocapi.audit.hash-arguments=true`) a SHA-256 hash
  of the arguments. Caller identity is extracted by a pluggable
  `AuditCallerIdentityProvider`; the default reads Spring Security's
  `SecurityContextHolder` when present and returns `anonymous`
  otherwise. No bundled encoder — users route the `mocapi.audit`
  logger to their SIEM / file sink with standard Logback config.
  Audit attaches at `@Order(200)`; `mocapi-logging`'s MDC
  customizers now pin to `@Order(100)` and `mocapi-o11y`'s
  observation customizers to `@Order(300)` so the in-flight
  interceptor chain runs MDC → audit → o11y → user → guard →
  validation → method. See [Audit](docs/audit.md).
- **Custom `ParameterResolver`s via the customizer SPI.** Each
  `*HandlerConfig` (tool, prompt, resource, resource-template)
  gains a `resolver(ParameterResolver<? super X>)` mutator that
  slots alongside the existing `interceptor(...)` and `guard(...)`
  entry points. Customizer beans (e.g. `CallToolHandlerCustomizer`)
  can now register bespoke resolvers — for patterns like
  `@CurrentTenant String tenant` pulled from the session — without
  forking the autoconfig. User resolvers are placed ahead of the
  structural catch-all (Jackson for tools, `StringMapArgResolver`
  for prompts and resource templates), so a specific `supports()`
  check always wins over the generic fallback. Builder signatures
  changed: `CallToolHandlers.build(...)` takes an `ObjectMapper`
  (the structural resolvers are constructed internally);
  `GetPromptHandlers.build(...)` and
  `ReadResourceTemplateHandlers.build(...)` take a
  `ConversionService`; none of the builders accept a resolver list
  any longer. See
  [docs/tools-guide.md](docs/tools-guide.md) ("Custom Parameter
  Resolvers") and [docs/prompts-guide.md](docs/prompts-guide.md).
- **New module `mocapi-spring-security-guards`.** First real `Guard`
  implementation mocapi ships. Two method-level annotations —
  `@RequiresScope(String[])` (all scopes required, AND semantics) and
  `@RequiresRole(String[])` (any role grants access, OR semantics) —
  placed on user `@McpTool` / `@McpPrompt` / `@McpResource` /
  `@McpResourceTemplate` methods cause the module's autoconfig
  (`MocapiSpringSecurityGuardsAutoConfiguration`, in
  `mocapi-autoconfigure`) to attach a `ScopeGuard` / `RoleGuard` to
  that handler via the customizer SPI. Both guards read
  `SecurityContextHolder.getContext().getAuthentication()` at check
  time; denial hides the handler from list operations and returns
  JSON-RPC `-32003` with a descriptive reason
  (`unauthenticated` / `missing scope(s): ...` / `insufficient role`).
  Role values may be bare (`ADMIN`) or prefixed (`ROLE_ADMIN`). The
  autoconfig is doubly `@ConditionalOnClass`-gated: on the feature
  module's `ScopeGuard` class and on Spring Security's
  `Authentication` class, so it stays dormant when either is absent.
  See [docs/guards.md](docs/guards.md) and
  [docs/authorization.md](docs/authorization.md) ("Per-handler
  authorization" section).
- **Guard SPI** (`com.callibrity.mocapi.server.guards`). Plugins attach
  per-handler `Guard`s via the existing `*HandlerCustomizer` beans; a
  guard's `check()` returns `Allow` or `Deny(reason)`. Evaluation is AND
  with short-circuit on first `Deny`. A denied guard both hides the
  handler from list operations (`tools/list`, `prompts/list`,
  `resources/list`, `resources/templates/list`) and rejects invocation
  with JSON-RPC code `-32003` (`JsonRpcErrorCodes.FORBIDDEN`) and message
  `"Forbidden: <reason>"`. The SPI carries no framework coupling — guard
  implementations reach into their own auth model (Spring Security,
  `McpSession.CURRENT`, a plain `ScopedValue`, …). See
  [docs/guards.md](docs/guards.md); the reference Spring Security
  implementation ships separately as `mocapi-spring-security-guards`.

- New module `mocapi-actuator-spring-boot-starter`: a Spring Boot
  Actuator endpoint at `/actuator/mcp` that returns a read-only
  inventory of every MCP tool / prompt / resource / resource-template
  registered on the node. The response is a JSON document with a
  `server` block (name, version, `protocolVersion`), a `counts`
  block, and per-kind descriptor lists. Tool entries carry
  `inputSchemaDigest` / `outputSchemaDigest` — SHA-256 hex prefixed
  `sha256:` — rather than full schema bodies (the full schemas are
  still available via MCP `tools/list`). Activation follows standard
  actuator rules: the autoconfig is guarded by
  `@ConditionalOnAvailableEndpoint`, so users opt in via
  `management.endpoints.web.exposure.include=mcp`. `BuildProperties`
  is optional; if absent the `server.version` field is simply
  omitted. No session state, no metrics fold-in — session
  introspection is out of scope for a per-node snapshot, and metrics
  already have `/actuator/metrics` + `/actuator/prometheus`.

- New module pair `mocapi-o11y` + `mocapi-o11y-spring-boot-starter`:
  single-interceptor observability for MCP handler invocations via
  the Micrometer Observation API. One `McpObservationInterceptor`
  wraps every `@McpTool` / `@McpPrompt` / `@McpResource` /
  `@McpResourceTemplate` call in an `Observation`, so the same code
  produces both metrics (when a `MeterObservationHandler` is
  registered) and distributed-tracing spans (when a
  `TracingObservationHandler` is registered) — whichever observation
  handlers the user has on their classpath participate automatically.

  Observation names: `mcp.tool`, `mcp.prompt`, `mcp.resource`,
  `mcp.resource_template`. Low-cardinality tags:
  `mcp.handler.kind` (`tool` / `prompt` / `resource` /
  `resource_template`) and `mcp.handler.name` (tool / prompt name, or
  resource URI / URI template). The standard `outcome` tag is added
  automatically by `DefaultMeterObservationHandler` on exception.

  The starter autoconfig activates only when an `ObservationRegistry`
  bean is present. Spring Boot 3+ auto-creates one whenever
  `spring-boot-starter-actuator` or any Micrometer Observation
  autoconfiguration is on the classpath, so adding this starter
  alongside e.g. `micrometer-registry-prometheus` or
  `micrometer-tracing-bridge-otel` just works. Stdio-only apps with
  no metrics / tracing stack on the classpath get no registry and no
  customizers wire — pure no-op.

  Wiring uses the per-handler customizer SPI (spec 180): four
  `*HandlerCustomizer` beans, one per handler kind, each closing over
  the descriptor's name / uri / uriTemplate at startup so the hot
  path does zero reflection.

- Per-handler customizer SPI in `mocapi-server`. Eight new interfaces —
  `CallToolHandlerConfig` / `CallToolHandlerCustomizer`,
  `GetPromptHandlerConfig` / `GetPromptHandlerCustomizer`,
  `ReadResourceHandlerConfig` / `ReadResourceHandlerCustomizer`, and
  `ReadResourceTemplateHandlerConfig` / `ReadResourceTemplateHandlerCustomizer` —
  let starter authors (observability, entitlements, rate-limiting) attach a
  `MethodInterceptor` to an individual handler while reading that handler's
  descriptor, target method, and target bean. Each `*HandlersAutoConfiguration`
  autowires the matching `List<*HandlerCustomizer>` (optional) and runs every
  customizer once per handler before the `MethodInvoker` is built.
  Customizer-added interceptors run after any bean-level interceptors and before
  any kind-specific trailing interceptors (e.g. the tool input-schema
  validator). The existing autowired
  `List<MethodInterceptor<? super JsonNode>>` (and prompt / resource / template
  analogs) path is unchanged for this release; a follow-up will migrate
  `mocapi-logging`'s MDC interceptor onto the new SPI.

- New module pair `mocapi-logging` + `mocapi-logging-spring-boot-starter`:
  an SLF4J MDC correlation interceptor for MCP handler invocations. Adding
  the starter registers a single `McpMdcInterceptor` methodical interceptor
  that stamps the following MDC attributes for the duration of every
  `@McpTool` / `@McpPrompt` / `@McpResource` / `@McpResourceTemplate`
  invocation and removes them on the way out — pre-existing MDC state
  from upstream filters is preserved.

  | Key                | Value                                                                   |
  |--------------------|-------------------------------------------------------------------------|
  | `mcp.session`      | Current MCP session id (only set when a session is bound).              |
  | `mcp.handler.kind` | One of `tool`, `prompt`, `resource`, `resource_template`.               |
  | `mcp.handler.name` | Tool / prompt name, or resource URI / URI template.                     |
  | `mcp.request`      | Reserved for JSON-RPC request id; wired by a follow-up spec.            |

  Drop the starter on the classpath and every log line emitted during a
  handler call — including lines from user handler code — carries the
  correlation keys automatically. Remove the starter and the keys stop
  appearing. There is no mocapi API addition either way. See
  [`docs/logging.md`](docs/logging.md) for the logback pattern snippet and
  the virtual-threads caveat.

- New `HandlerKinds` utility in `mocapi-api`
  (`com.callibrity.mocapi.api.handlers`). Tiny annotation-introspection
  helper shared by the observability starters (logging today, metrics and
  tracing next) so every starter tags handlers with the same
  `tool` / `prompt` / `resource` / `resource_template` strings.

### Changed

- `mocapi-streamable-http-transport` now propagates request-thread
  context across the per-call virtual-thread spawn in
  `StreamableHttpController.handleCall`. The controller takes an
  injected `io.micrometer.context.ContextSnapshotFactory` bean
  (auto-configured in `StreamableHttpAutoConfiguration` under
  `@ConditionalOnMissingBean`), captures a snapshot on the request
  thread, and wraps the handler `Runnable` via
  `ContextSnapshot.wrap(...)` before `Thread.ofVirtual().start(...)`.
  Every `ThreadLocalAccessor` registered via the
  `context-propagation` SPI is restored on the handler VT — out of
  the box that means Spring Security's `SecurityContextHolder`,
  Micrometer's observation scope, SLF4J MDC, and anything else that
  ships an accessor. Unblocks Spring Security-backed guards and
  proper tracing parent linkage (spec 183 needs this so `mcp.tool` /
  `mcp.prompt` spans are children of the inbound HTTP span instead
  of orphans). Stdio transport is unchanged — no VT boundary
  crossed there.
- `mocapi-logging` MDC interceptor now attaches per-handler via the
  customizer SPI introduced in the previous entry, instead of riding
  the global `MethodInterceptor<? super ...>` bean-autowiring path.
  `MocapiLoggingAutoConfiguration` exposes four beans
  (`CallToolHandlerCustomizer`, `GetPromptHandlerCustomizer`,
  `ReadResourceHandlerCustomizer`,
  `ReadResourceTemplateHandlerCustomizer`); each reads the handler's
  descriptor name / uri / uriTemplate and attaches an
  `McpMdcInterceptor` with the kind and name baked in at startup.
  Same keys (`mcp.handler.kind`, `mcp.handler.name`, `mcp.session`),
  same scope (from handler-chain entry to exit), no user-visible
  behavior change. Side effect: the ripcurl JSON-RPC dispatch layer
  no longer runs MDC code — previously a `MethodInterceptor<Object>`
  bean was double-picked-up there and produced stale or null MDC
  values on ripcurl-internal log lines; those log lines no longer
  show MDC keys at all. The hot path also drops a per-call
  `HandlerKinds.kindOf` / `nameOf` reflective lookup.
- `mocapi-jakarta-validation-spring-boot-starter` and
  `mocapi-logging-spring-boot-starter` now depend on `mocapi-server`
  directly instead of pulling in
  `mocapi-streamable-http-spring-boot-starter` transitively. These
  feature starters are transport-agnostic — a stdio-only (or
  future-transport-only) consumer adding validation or MDC logging
  no longer drags the HTTP stack in for the ride. Migration: users
  who relied on these starters implicitly bringing the HTTP transport
  must now declare `mocapi-streamable-http-spring-boot-starter`
  explicitly. In practice most consumers already declare a transport
  starter, so this is a no-op for them.
  `mocapi-oauth2-spring-boot-starter` still depends on the HTTP
  starter — OAuth2 resource-server validation is HTTP-specific.

- Bumped Methodical to `0.6.0` and ripcurl to `2.7.0`. Methodical 0.6
  replaces the old stateful `MethodInvokerFactory` (which carried a
  per-factory resolver list) with a stateless factory plus a
  `Consumer<MethodInvokerConfig<A>>` customizer passed on each
  `create(...)` call; resolvers and interceptors are supplied per
  invoker. Every handler-discovery helper
  (`CallToolHandlers#discover`, `GetPromptHandlers#discover`,
  `ReadResourceHandlers#discover`,
  `ReadResourceTemplateHandlers#discover`) now threads the new
  customizer API and accepts a typed
  `List<MethodInterceptor<? super T>>` that each handler's invoker
  wraps around the reflective call. The four handler autoconfigs
  autowire that list from the Spring context
  (`@Autowired(required = false)`), so a downstream starter can ship
  cross-cutting behavior (MDC, tracing, metrics, rate limiting,
  entitlements) as a plain `MethodInterceptor` bean with no addition
  to any mocapi API — drop the starter on the classpath and it
  auto-wires into every handler of the matching kind. Tool
  input-schema validation moved out of `McpToolsService` into a
  per-handler `InputSchemaValidatingInterceptor` appended innermost
  per `CallToolHandler`; the service's `validateInput`,
  `getInputSchema`, and `inputSchemas` cache are gone. Output
  schemas are still not validated — they remain descriptive metadata
  clients read from `tools/list`. Jackson's `Jackson3ParameterResolver`
  moved from Methodical's retired factory-level wiring into the
  per-invoker tool resolver list (first-match-wins ordering:
  `McpToolContextResolver` and `McpToolParamsResolver` run before
  the greedy Jackson fallback). Jakarta validation wiring now goes
  through Methodical's new `JakartaValidationInterceptor` bean
  instead of the retired `MethodValidatorFactory` /
  `JakartaMethodValidatorFactory` SPI; it rides in on the same
  per-kind interceptor autowiring. No end-to-end behavior change —
  constraint violations still surface as `-32602` for prompts and
  resources and as `CallToolResult { isError: true }` for tools.

### Breaking changes

- Removed the class-level `@ToolService`, `@PromptService`, and
  `@ResourceService` annotations from `mocapi-api`. Handler discovery
  no longer short-circuits through class-level markers: a single pass
  over every bean in the `ApplicationContext` (centralized in the new
  `HandlerMethodsCache`) groups `(bean, method)` pairs by which
  method-level annotation they carry (`@McpTool`, `@McpPrompt`,
  `@McpResource`, `@McpResourceTemplate`), and each kind's handler
  autoconfig consumes its slice through a per-method
  `CallToolHandlers.build(...)` / `GetPromptHandlers.build(...)` /
  `ReadResourceHandlers.build(...)` / `ReadResourceTemplateHandlers.build(...)`
  helper. The old `discover(bean, …)` helpers that walked a bean's
  methods themselves are gone. Measured startup cost of the all-bean
  scan is sub-100 ms even for context sizes in the thousands —
  negligible vs. Spring Boot's own startup work. Migration is a
  three-annotation delete:
  ```
  -@ToolService
   @Component
   public class MyTools { … }
  ```
  Users who registered their handler class as a `@Bean` (not
  `@Component`) don't need to change anything — the method annotation
  is the opt-in, and any bean-hood mechanism is fine.

- Renamed the four method-level handler annotations to drop the
  `Method` suffix and adopt the `Mcp` domain prefix:
  `@ToolMethod` → `@McpTool`, `@PromptMethod` → `@McpPrompt`,
  `@ResourceMethod` → `@McpResource`,
  `@ResourceTemplateMethod` → `@McpResourceTemplate`. Packages are
  unchanged. The class-level `@ToolService` / `@PromptService` /
  `@ResourceService` annotations stay as-is. Purely cosmetic — no
  behavior change. Migration is a find-and-replace of four tokens:
  `sed -i '' -e 's/@ToolMethod/@McpTool/g' -e 's/@PromptMethod/@McpPrompt/g' -e 's/@ResourceTemplateMethod/@McpResourceTemplate/g' -e 's/@ResourceMethod/@McpResource/g'`
  (run the `ResourceTemplateMethod` replacement before
  `ResourceMethod` since the latter is a substring of the former).
- Removed the `McpResourceTemplate` and `McpResourceTemplateProvider`
  interfaces from `mocapi-api`. Resource-template discovery is purely
  annotation-driven: every `@ResourceTemplateMethod` on a
  `@ResourceService` bean produces a `ReadResourceTemplateHandler`
  (server-internal) that `McpResourcesService` dispatches to via a
  `Map<UriTemplate, ReadResourceTemplateHandler>` after fixed-URI
  lookup misses. No user code implemented these SPI types in
  practice — resource templates are declared with annotations, not
  by hand — so this change is source-invisible for typical
  applications. The internal `AnnotationMcpResourceTemplate` /
  `ResourceServiceMcpResourceTemplateProvider` classes are gone;
  their logic moved to
  `com.callibrity.mocapi.server.resources.ReadResourceTemplateHandlers#discover`
  and `MocapiServerResourcesAutoConfiguration`. After this change
  mocapi has no public handler-SPI interfaces — tools, prompts,
  resources, and resource templates are all annotation-driven.

- Removed the `McpResource` and `McpResourceProvider` interfaces from
  `mocapi-api`. Fixed-URI resource discovery is purely
  annotation-driven: every `@ResourceMethod` on a `@ResourceService`
  bean produces a `ReadResourceHandler` (server-internal) that
  `McpResourcesService` dispatches to via a `Map<String,
  ReadResourceHandler>` keyed by URI. No user code implemented these
  SPI types in practice — resources are declared with annotations, not
  by hand — so this change is source-invisible for typical
  applications. The internal `AnnotationMcpResource` /
  `ResourceServiceMcpResourceProvider` classes are gone; their logic
  moved to
  `com.callibrity.mocapi.server.resources.ReadResourceHandlers#discover`
  and `MocapiServerResourcesAutoConfiguration`.

- Removed the `McpPrompt` and `McpPromptProvider` interfaces from
  `mocapi-api`. Prompt discovery is purely annotation-driven: every
  `@PromptMethod` on a `@PromptService` bean produces a
  `GetPromptHandler` (server-internal) that `McpPromptsService`
  dispatches to directly. No user code implemented these SPI types
  in practice — prompts are declared with annotations, not by hand
  — so this change is source-invisible for typical applications.
  The internal `AnnotationMcpPrompt` /
  `PromptServiceMcpPromptProvider` classes are gone; their logic
  moved to
  `com.callibrity.mocapi.server.prompts.GetPromptHandlers#discover`.

- Removed the `McpTool` and `McpToolProvider` interfaces from
  `mocapi-api`. Tool discovery is purely annotation-driven: every
  `@ToolMethod` on a `@ToolService` bean produces a
  `CallToolHandler` (server-internal) that `McpToolsService`
  dispatches to directly. No user code implemented these SPI types
  in practice — tools are declared with annotations, not by hand —
  so this change is source-invisible for typical applications. The
  internal `AnnotationMcpTool` / `ToolServiceMcpToolProvider`
  classes are gone; their logic moved to
  `com.callibrity.mocapi.server.tools.CallToolHandlers#discover`.

- `McpToolContext` no longer exposes the eight per-level log convenience
  methods (`debug`, `info`, `notice`, `warning`, `error`, `critical`,
  `alert`, `emergency`). Tools now obtain an SLF4J-shaped `McpLogger`
  via `ctx.logger(name)` (or `ctx.logger()` for one named after the
  current handler). The new logger supports `{}`-style parameterized
  formatting through SLF4J's `MessageFormatter`.

  Migration:

  ```java
  // Before
  ctx.info("catalog", "took " + ms + "ms");

  // After
  ctx.logger("catalog").info("took {}ms", ms);
  // or, to reuse the handler name:
  ctx.logger().info("took {}ms", ms);
  ```

  The underlying `ctx.log(LoggingLevel, String, String)` method is
  unchanged and remains available for callers that want to pick a
  level dynamically.

### Changed

- `CallToolHandlers#discover` and `GetPromptHandlers#discover` are
  now pure Java helpers with zero Spring imports. They take a
  single `@ToolService` / `@PromptService` bean directly and a
  `UnaryOperator<String>` value resolver instead of an
  `ApplicationContext` and Spring's `StringValueResolver`. The
  `MocapiServer*AutoConfiguration` classes own the bean scan and
  adapt the Spring resolver via `::resolveStringValue`. The helpers
  are server-internal — no downstream-facing API surface change.

## [0.10.0] - 2026-04-18

### Added

- Auto-derivation of `mocapi.oauth2.resource` from the Spring Boot
  `spring.security.oauth2.resourceserver.jwt.audiences` property.
  When `audiences` has exactly one entry and `mocapi.oauth2.resource`
  is unset, mocapi publishes that single audience as the RFC 9728
  protected-resource metadata `resource` field. Common case for
  Auth0 / Okta / Keycloak / Entra setups with one logical API.
  Removes the duplicate-string-in-two-properties ceremony that the
  0.9.0 configuration required.

### Changed

- **Startup-time invariant**: `mocapi.oauth2.resource` (whether
  explicitly set or auto-derived) must be a member of the configured
  `spring.security.oauth2.resourceserver.jwt.audiences` list. A
  mismatch fails at application start with a descriptive error
  naming both the rejected resource and the accepted audiences.
  Rationale: clients that follow the protected-resource metadata
  document request tokens bound to the advertised `resource`
  identifier; if that identifier isn't in the server's accepted
  audiences, every token the client obtains would be rejected
  during validation. Catching that at startup is cheaper than a
  silently-broken deployment where every MCP request returns 401.

### Notes

- `@NotBlank` is no longer enforced on `mocapi.oauth2.resource` —
  the property becomes optional with the auto-derivation handling
  the common case. Applications that were already setting the
  property with a matching audience keep working unchanged.
- Documentation (`docs/authorization.md`) updated with the
  minimum-configuration example (two Spring Boot properties, no
  `mocapi.oauth2.*` needed), the recommended `jwk-set-uri` pattern
  to skip Spring's OIDC discovery HTTP call at startup, and an
  explicit note about the resource-must-be-in-audiences invariant.

## [0.9.0] - 2026-04-18

### Added

- New `mocapi-jakarta-validation-spring-boot-starter` pom-only starter
  that turns on Jakarta Bean Validation across mocapi's reflective-
  dispatch surface. Bundles `spring-boot-starter-validation`,
  `methodical-jakarta-validation`, and `ripcurl-jakarta-validation`.
  Once on the classpath, `@NotBlank`/`@Size`/`@Pattern`/etc. on user
  `@ToolMethod` / `@PromptMethod` / `@ResourceTemplateMethod`
  parameters surface as MCP-spec-idiomatic errors per handler type:
  `tools/call` violations produce `CallToolResult.isError=true` (the
  spec's "Input validation errors" path for LLM self-correction),
  while `prompts/get` and `resources/read` violations produce JSON-RPC
  `-32602 Invalid params` with per-violation `{field, message}` detail
  in the response's `data` field. Mocapi's internal protocol handlers
  deliberately keep their hand-rolled checks so mocapi's own contract
  is always enforced regardless of consumer classpath — this starter
  is user-code-only. See `docs/validation.md` for setup and
  `examples/jakarta-validation` for a runnable app.
- New `mocapi-oauth2` module and `mocapi-oauth2-spring-boot-starter`
  that wire OAuth2 resource-server protection for the Streamable HTTP
  transport per MCP 2025-11-25 authorization. Adds bearer-token
  validation on the MCP endpoint, a `401 WWW-Authenticate` challenge
  with `resource_metadata="..."` (RFC 8707), and an RFC 9728
  protected-resource metadata document served at
  `/.well-known/oauth-protected-resource`. Token validation (decoder,
  issuer, audience) uses the standard Spring Boot
  `spring.security.oauth2.resourceserver.jwt.*` properties; mocapi
  fills in the metadata document from `mocapi.oauth2.*` with
  fall-back to the configured `issuer-uri`. Two extension hooks —
  `OAuth2ProtectedResourceMetadataCustomizer` and
  `MocapiOAuth2SecurityFilterChainCustomizer` — let apps append
  claims or layer authorization rules without redeclaring the chain.
  End-to-end integration test bundles Spring Authorization Server
  in-process to verify the full `client_credentials` → bearer → `/mcp`
  flow. See `docs/authorization.md` for setup.
- Opaque (non-JWT) access token support in `mocapi-oauth2`. When
  `spring.security.oauth2.resourceserver.opaquetoken.*` is configured
  instead of `jwt.*`, the chain switches to RFC 7662 introspection.
  Mocapi wraps Spring's `OpaqueTokenIntrospector` with an
  audience-enforcing decorator so the MCP-mandated `aud` check still
  runs (Spring's opaque path does not include an audience validator
  by default). JWT and opaque modes are mutually exclusive; JWT wins
  if both happen to be configured.

## [0.8.0] - 2026-04-18

### Added

- MCP `completion/complete` support. Mocapi now advertises the
  `completions` server capability and responds to
  `completion/complete` with prefix-filtered suggestions drawn from
  the argument metadata it already has. A `@PromptMethod` parameter
  typed as a Java `enum`, or a `String` parameter annotated with
  `@Schema(allowableValues = {...})`, automatically surfaces its
  candidate values as completions. The same applies to
  `@ResourceTemplateMethod` URI-template variables. Prompts that
  take a whole `Map<String, String>` and plain `String`/number
  arguments contribute no candidates — the response is simply empty,
  matching the MCP spec's "best effort" wording. Up to 100 values
  per response. No new user-facing API: existing enum-typed
  parameters get completion for free. Covers the `completion-complete`
  conformance scenario that previously failed; conformance is now
  37/39 (the remaining failures are `resources-subscribe` and
  `resources-unsubscribe`).
- New `mocapi-bom` module — a Bill of Materials that pins every
  mocapi artifact version in one place. Import it into your own
  `dependencyManagement` with `<scope>import</scope>` and then omit
  `<version>` on individual mocapi dependencies. Useful once you depend
  on more than one coordinate (e.g., a starter plus `mocapi-prompts-mustache`).

### Fixed

- `central-publishing-maven-plugin` ignores the standard
  `maven.deploy.skip` property, which meant the 0.7.0 release
  accidentally pushed every example module and `mocapi-conformance`
  to Maven Central. Added release-profile `<skipPublishing>true</skipPublishing>`
  overrides in `examples/pom.xml` (cascades to every example) and in
  `mocapi-conformance/pom.xml`. From 0.8.0 forward only the real
  library artifacts (plus the new `mocapi-bom`) will publish.
  0.7.0's example coordinates on Central are immutable and will
  remain but should be ignored — there are no consumers.
- `McpCompletionsService.complete` would throw NPE on a request whose
  `argument` record itself was absent (the MCP spec says it's required
  but a malformed request could still arrive). Pulled the null guard
  to the top of `complete` so both candidate lookup and prefix filter
  always see a non-null argument, and return a well-formed empty
  `CompleteResult` for the missing-argument case.

### Changed

- `examples/example-autoconfigure` — the shared module every backend
  example depends on — now registers a `@PromptService` (template-backed
  `summarize` with an enum detail argument) and a `@ResourceService`
  (`docs://readme` fixed resource plus `env://{stage}/config` template
  with enum stage variable) alongside the existing tool beans. Running
  any example now shows the full trio of MCP capabilities, and both
  enum-completion paths are exercised at startup.
- Annotation-discovered methods (`@ToolMethod`, `@PromptMethod`,
  `@ResourceMethod`, `@ResourceTemplateMethod`) are now sorted by
  method name inside each service bean before registration. The JVM
  makes no ordering guarantee for `Class.getDeclaredMethods` / the
  Apache Commons `MethodUtils` wrapper, so startup logs could flap
  across unrelated refactors. Sorting makes startup output
  deterministic.

### Documentation

- `mocapi-conformance/README.md`: the pending-scenarios table
  referenced resources and prompts as "not yet implemented" — both
  are fully wired up in the harness. Rewrote to list the actual
  scenarios being exercised. Also dropped a stale `mocapi-compat`
  reference after the module was renamed to `mocapi-conformance`
  (directory, artifact, and Java package).
- `docs/architecture.md` gains a new "Startup Logging" section
  cataloging the log line format for every provider (tool, prompt,
  resource, plus the nested completion-registration sub-lines).
  Each of the tool, prompt, and resource guides gains a pointer to
  the new section.
- `docs/prompts-guide.md` and `docs/resources-guide.md` gain
  dedicated "Argument Completions" / "Path Variable Completions"
  sections documenting how enum-typed parameters and
  `@Schema(allowableValues = {...})` surface as completions.
- Dropped the stale "Completions" entry from the
  "What Mocapi Does Not Implement" list in `docs/architecture.md`.

## [0.7.0] - 2026-04-17

### Breaking changes

- Starter and transport artifacts renamed for symmetry. Update your
  `pom.xml` coordinates:
  - `mocapi-spring-boot-starter` → `mocapi-streamable-http-spring-boot-starter`
  - `mocapi-transport-streamable-http` → `mocapi-streamable-http-transport`
  - `mocapi-transport-stdio` → `mocapi-stdio-transport`
  The new names put each starter and its transport adjacent in Maven
  Central listings and `mvn dependency:tree` output, and make the
  transport an explicit part of every starter coordinate.

### Added

- New `mocapi-stdio-spring-boot-starter` — mirrors
  `mocapi-streamable-http-spring-boot-starter` for stdio deployments.
  Pulls in `mocapi-server` + `mocapi-stdio-transport` +
  `methodical-jackson3`. Stdio apps can now depend on one coordinate
  instead of wiring the transport and supporting libraries by hand.
- Spring property placeholder (`${...}`) resolution in annotation
  strings. Any `name`, `title`, `description`, `uri`, `uriTemplate`, or
  `mimeType` on `@ToolMethod`, `@PromptMethod`, `@ResourceMethod`, or
  `@ResourceTemplateMethod` now flows through the Spring environment at
  registration time, so long descriptions and URIs can live in
  `application.yml` instead of inline on the annotation. Missing
  placeholders fail fast at startup with a
  `PlaceholderResolutionException` rather than leaking the literal
  `${...}` text into MCP responses.

### Documentation

- README, `docs/architecture.md`, `CONTRIBUTING.md`, and `PRD.md`
  updated for the new starter/transport coordinates.

## [0.6.0] - 2026-04-17

### Added

- New `mocapi-transport-stdio` module — MCP transport over newline-delimited
  JSON-RPC on stdin/stdout, for clients that launch the server as a
  subprocess (Claude Desktop, Cursor, MCP Inspector). Enabled by
  `mocapi.stdio.enabled=true`; transport is off by default so non-stdio
  apps can't accidentally corrupt stdout.
- New `examples/stdio` example — minimal echo-tool server launchable by any
  MCP stdio client. Ships with a `logback-spring.xml` that routes all
  logging to stderr (stdout is reserved for protocol traffic) and a README
  covering Claude Desktop setup, native-image builds, and a curl-style
  smoke test.
- Project-wide test readability: every test class now uses
  `@DisplayNameGeneration(ReplaceUnderscores.class)` with snake_case method
  names and `Capitalized_with_underscores` `@Nested` groupings. IDE test
  output and CI reports read as natural sentences.

### Documentation

- Root README and `docs/architecture.md` rewritten to describe both
  transports (HTTP + stdio) rather than just HTTP. New "Transports"
  section in architecture.md compares when to use each.

## [0.5.0] - 2026-04-17

### Breaking changes

- `StreamableHttpController` constructor now takes `SseStreamFactory` instead
  of `Odyssey` and `masterKey` (it still takes `ObjectMapper` for error
  bodies). Applications providing a custom `StreamableHttpController` bean
  must switch to the new constructor signature; default auto-configuration
  continues to wire everything automatically.
- `StreamableHttpController.SESSION_ID_HEADER` moved to
  `StreamableHttpTransport.SESSION_ID_HEADER`. Callers referencing the
  constant by its fully qualified name must update the import.
- `SynchronousTransport` and `OdysseyTransport` are removed; both are
  subsumed by the new lazy `StreamableHttpTransport` (package-private).
- The SSE priming event (`PRIMING` event ID) previously sent on GET stream
  subscribe is gone. Clients that relied on a `Last-Event-ID` anchor
  appearing before any real events must switch to reconnecting with the
  `Last-Event-ID` of the most recent real event they received.

### Added

- Lazy HTTP transport: every `JsonRpcCall` POST now runs through a single
  transport that chooses JSON vs SSE based on the first outbound message.
  Tools that only return a response receive `Content-Type: application/json`;
  tools that emit progress, logging, elicitation, or sampling upgrade to
  `text/event-stream` on the first non-response `send()`.
- New `com.callibrity.mocapi.transport.http.writer` package with a sealed
  `MessageWriter` state machine — `DirectMessageWriter` (initial),
  `SseMessageWriter`, `ClosedMessageWriter`. Transitions are explicit; new
  response shapes can be added by introducing another `MessageWriter`.
- New `com.callibrity.mocapi.transport.http.sse` package exposing
  `SseStream`, `SseStreamFactory`, and `DefaultSseStreamFactory`. All SSE
  plumbing (stream creation, subscription, encrypting event mapper, resume)
  now lives behind the factory.
- TRACE-level logging on every writer transition
  (`Direct → Closed`, `Direct → SSE`, `SSE → SSE`, `SSE → Closed`, plus a
  `WARN` when a write is rejected against a closed writer). Enable with
  `logging.level.com.callibrity.mocapi.transport.http.writer=TRACE`.

### Changed

- `POST /mcp` handler now returns `CompletableFuture<ResponseEntity<Object>>`
  and runs every `JsonRpcCall` on a virtual thread. Spring MVC releases the
  servlet thread until the future resolves. Notification and response POSTs
  still 202 ACCEPTED synchronously.
- `Ciphers` utility moved from `com.callibrity.mocapi.transport.http` to
  `com.callibrity.mocapi.transport.http.sse`. Internal utility — the move is
  documented here for completeness.

### Documentation

- `docs/architecture.md` rewritten to describe the lazy transport and
  `MessageWriter` state machine.

## [0.4.1] - 2026-04-16

### Fixed

- Native-image builds failed at runtime when json-sKema tried to load its
  JSON Schema draft meta-schemas from the classpath, because the library
  does not yet ship `META-INF/native-image/reachability-metadata.json`.
  `MocapiRuntimeHints` now registers the `json-meta-schemas/**` resource
  patterns so those files survive a `native-image` build. Belt-and-
  suspenders once json-sKema publishes its own metadata.

## [0.4.0] - 2026-04-16

### Added

- Spring AOT hints so Mocapi apps can be compiled with GraalVM
  `native-image` without hand-maintaining a reflection config.
  `MocapiServicesAotProcessor` (a `BeanRegistrationAotProcessor`)
  walks every `@ToolService`, `@PromptService`, and `@ResourceService`
  bean, registering `ExecutableMode.INVOKE` hints on each
  `@ToolMethod`, `@PromptMethod`, `@ResourceMethod`, and
  `@ResourceTemplateMethod` plus Jackson binding hints on every
  parameter type and non-void return type. `MocapiRuntimeHints` (a
  `RuntimeHintsRegistrar`) registers binding hints for `McpSession`
  and scans `com.callibrity.mocapi.model` at AOT build time so every
  wire-envelope type, sealed-hierarchy permit, and future model
  addition is covered automatically. Hooks wired via
  `META-INF/spring/aot.factories`; no-op for JIT builds.
- `docs/native-image-hints.md` documents what Mocapi ships, which
  surfaces Spring AOT handles on its own, and the cowork-connector
  verification recipe under the GraalVM tracing agent.

### Requirements

- Ripcurl bumped from 2.3.0 to 2.5.0, which introduces Ripcurl's own
  AOT processor for `@JsonRpcService` beans and a `RuntimeHintsRegistrar`
  for the `JsonRpcMessage` sealed hierarchy. Mocapi's own hints rely on
  Ripcurl carrying its half of the AOT story.
- Odyssey bumped from 0.9.0 to 0.10.0, which ships AOT hints for its
  own journaling internals. No API changes required in Mocapi.
- Substrate bumped from 0.6.0 to 0.7.0 (transitive with Odyssey 0.10.0).
  No API changes required in Mocapi.

## [0.3.0] - 2026-04-15

### Changed

- Migrated to Odyssey 0.9.0. Per-stream operations are now expressed via
  an `OdysseyStream<T>` handle obtained from `Odyssey.stream(name, type)`;
  the old `Odyssey.publisher/subscribe/resume` facade methods are gone.
  `OdysseyTransport` now wraps an `OdysseyStream` and the controller uses
  one handle per request (publish and subscribe on the same handle).
- SSE priming event for tool-call streams is now emitted through the new
  `SubscriberConfig.onSubscribe` hook, which fires after the writer loop
  opens the connection and before any journal events. Closes a
  previously-latent race where the priming event could land after an
  early journal event.

### Requirements

- Odyssey bumped from 0.8.1 to 0.9.0.
- Substrate bumped from 0.4.0 to 0.6.0 (transitive with Odyssey 0.9.0).
  Substrate now throws a distinct `AtomNotFoundException` for operations
  targeting a never-existed or fully-evicted atom, separate from
  `AtomExpiredException`. `AtomMcpSessionStore` now catches both on
  `update`, `find`, `touch`, and `delete`, preserving the previous
  "session is gone, no-op" behavior.

## [0.2.0] - 2026-04-14

### Added

- `ReadResourceResult.ofText(uri, mimeType, text)` and
  `ReadResourceResult.ofBlob(uri, mimeType, ...)` static factories for the
  common single-entry case. The `byte[]` overload base64-encodes
  automatically.
- `BlobResourceContents.of(uri, mimeType, byte[] bytes)` static factory
  handling base64 encoding in one place, reusable when assembling
  multi-entry `ReadResourceResult`s directly.
- Compat server and resources guide updated to use the new factories.
- `PromptTemplate` and `PromptTemplateFactory` interfaces in `mocapi-api`
  (`com.callibrity.mocapi.api.prompts.template`) for engine-agnostic prompt
  templating. Factory takes raw `String` template source; implementations
  compile and cache.
- `mocapi-prompts-mustache` module providing a JMustache-backed
  `PromptTemplateFactory`. Uses the identity escaper (prompt text is LLM
  input, not browser output) and treats missing keys as empty strings by
  default. Ships an auto-config gated on `com.samskivert.mustache.Mustache`
  presence; user-supplied `PromptTemplateFactory` beans take precedence.
- `mocapi-prompts-spring` module providing a `PromptTemplateFactory` backed
  by Spring's own `PropertyPlaceholderHelper`. Syntax is `${name}` with
  `${name:default}` fallbacks and `\${name}` escaping. Zero new dependencies
  for Spring Boot apps — `spring-core` is already on the classpath.
- Annotation-driven prompt registration via `@PromptService` + `@PromptMethod`. Method
  parameters bind from the incoming argument map via Spring's `ConversionService`,
  supporting strings, primitives, enums, `java.time` types, and any custom
  `Converter<String, T>`. A `Map<String, String>` parameter receives the whole
  argument map.
- Annotation-driven resource registration via `@ResourceService` with two method-level
  annotations: `@ResourceMethod` for fixed URIs and `@ResourceTemplateMethod` for
  RFC 6570 URI templates. Path variables bind to method parameters by name using the
  same `StringMapArgResolver` as prompt arguments.
- `docs/prompts-guide.md` and `docs/resources-guide.md` documenting the new
  annotations with argument-binding, URI-template, and return-type coverage.
- README Quick Start now includes prompt and resource examples alongside tools.

### Changed

- Tool annotation scanning now builds a per-invoker Methodical resolver chain
  instead of relying on globally-registered `ParameterResolver` beans. Dropped the
  `@Bean`-exposed `McpToolContextResolver` and `McpToolParamsResolver` — the
  `ToolServiceMcpToolProvider` constructs them once and hands them to each
  `AnnotationMcpTool` invoker. No user-facing API change unless you were relying
  on those beans directly.
- Return-type and parameter-shape validation failures in the annotation scanners
  now throw `IllegalArgumentException` (previously `IllegalStateException`), since
  the violation is in the declared method signature.

### Documentation

- Configuration guide now includes commands (OpenSSL, Python, JShell) for
  generating a base64-encoded 32-byte AES-256 value suitable for
  `mocapi.session-encryption-master-key`.

### Requirements

- Methodical bumped from 0.3.0 to 0.4.0 for the per-invoker resolver API.

## [0.1.0] - 2026-04-14

Initial public release on Maven Central.

[Unreleased]: https://github.com/callibrity/mocapi/compare/1.4.0...HEAD
[1.4.0]: https://github.com/callibrity/mocapi/releases/tag/1.4.0
[1.3.0]: https://github.com/callibrity/mocapi/releases/tag/1.3.0
[1.2.0]: https://github.com/callibrity/mocapi/releases/tag/1.2.0
[1.1.0]: https://github.com/callibrity/mocapi/releases/tag/1.1.0
[1.0.0]: https://github.com/callibrity/mocapi/releases/tag/1.0.0
[0.17.0]: https://github.com/callibrity/mocapi/releases/tag/0.17.0
[0.16.0]: https://github.com/callibrity/mocapi/releases/tag/0.16.0
[0.15.0]: https://github.com/callibrity/mocapi/releases/tag/0.15.0
[0.14.0]: https://github.com/callibrity/mocapi/releases/tag/0.14.0
[0.13.0]: https://github.com/callibrity/mocapi/releases/tag/0.13.0
[0.12.1]: https://github.com/callibrity/mocapi/releases/tag/0.12.1
[0.12.0]: https://github.com/callibrity/mocapi/releases/tag/0.12.0
[0.11.0]: https://github.com/callibrity/mocapi/releases/tag/0.11.0
[0.10.0]: https://github.com/callibrity/mocapi/releases/tag/0.10.0
[0.9.0]: https://github.com/callibrity/mocapi/releases/tag/0.9.0
[0.8.0]: https://github.com/callibrity/mocapi/releases/tag/0.8.0
[0.7.0]: https://github.com/callibrity/mocapi/releases/tag/0.7.0
[0.6.0]: https://github.com/callibrity/mocapi/releases/tag/0.6.0
[0.5.0]: https://github.com/callibrity/mocapi/releases/tag/0.5.0
[0.4.1]: https://github.com/callibrity/mocapi/releases/tag/0.4.1
[0.4.0]: https://github.com/callibrity/mocapi/releases/tag/0.4.0
[0.3.0]: https://github.com/callibrity/mocapi/releases/tag/0.3.0
[0.2.0]: https://github.com/callibrity/mocapi/releases/tag/0.2.0
[0.1.0]: https://github.com/callibrity/mocapi/releases/tag/0.1.0
