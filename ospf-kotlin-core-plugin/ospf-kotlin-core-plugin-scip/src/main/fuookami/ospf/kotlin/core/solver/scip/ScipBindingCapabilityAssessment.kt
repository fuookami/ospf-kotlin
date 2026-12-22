/** JSCIP binding capability assessment. / JSCIP binding 能力评估。 */
package fuookami.ospf.kotlin.core.solver.scip

/**
 * Capabilities detected at runtime from the loaded JSCIP binding. /
 * 从已加载 JSCIP binding 运行时探测到的能力。
 *
 * Detection is reflective (class/method presence plus the binding's own capability declaration),
 * never inferred from compiling against a newer JAR: a binding that compiles but does not expose an
 * API at runtime is reported as false. /
 * 探测基于反射（类/方法存在性以及 binding 自身的能力声明），不从“能对新 JAR 编译”推断能力：编译通过但
 * 运行时未暴露的 API 一律报告 false。
 *
 * @property bindingVersion Runtime binding version, e.g. `jscip-1.0.1`; `jscip-1.0.0` is the legacy baseline when no metadata is exposed. / 运行时 binding 版本，如 `jscip-1.0.1`；无元数据时按 legacy 基线 `jscip-1.0.0` 记录。
 * @property reusableOriginalModel Original-model reuse API is present (`freeTransform` + `changeOrig*` + `ReusableOriginalModel`). / 存在 original-model 复用 API。
 * @property incrementalBoundUpdates In-place bound mutation during solve; never claimed (only original-model reuse or objective-only reoptimization exists). / 求解中原地变量界更新；不声明。
 * @property probing Probing transaction API is present (`startProbing`/`newProbingNode`/`backtrackProbing`/`endProbing`/`fixVarProbing`/`propagateProbing` + `ProbingSession`/`ProbingResult`). / 存在 probing 事务 API。
 * @property reoptimizationObjectiveOnly Binding declares `ReoptimizationObjectiveOnly`. / binding 声明 objective-only reoptimization。
 * @property reoptimizationBounds Binding declares `ReoptimizationBounds`. / binding 声明 bounds reoptimization。
 * @property reoptimizationConstraints Binding declares `ReoptimizationConstraints`. / binding 声明 constraints reoptimization。
 * @property conflictGraph Structured conflict member/snapshot API is present; always false on SCIP 9.2.4 (`RejectedByEvidence`). / 存在结构化 conflict 成员/快照 API；SCIP 9.2.4 上恒为 false（`RejectedByEvidence`）。
 * @property nativeResume Native checkpoint/resume API is present; always false (`RejectedByUpstreamApi`). / 存在 native checkpoint/resume API；恒为 false（`RejectedByUpstreamApi`）。
 * @property fallback Fallback strategy for unavailable incremental capabilities. / 缺少增量能力时的降级策略。
 * @property reasons Per-capability probe results and degradation reasons. / 逐项探测结果与降级原因。
 */
data class ScipBindingCapabilityAssessment(
    val bindingVersion: String,
    val reusableOriginalModel: Boolean,
    val incrementalBoundUpdates: Boolean,
    val probing: Boolean,
    val reoptimizationObjectiveOnly: Boolean,
    val reoptimizationBounds: Boolean,
    val reoptimizationConstraints: Boolean,
    val conflictGraph: Boolean,
    val nativeResume: Boolean,
    val fallback: String,
    val reasons: List<String>
) {
    /** Compact one-line summary recorded in solver provenance. / 记录到 solver provenance 的紧凑摘要。 */
    fun summary(): String {
        return listOf(
            "bindingVersion=$bindingVersion",
            "reusableOriginalModel=$reusableOriginalModel",
            "incrementalBoundUpdates=$incrementalBoundUpdates",
            "probing=$probing",
            "reoptimizationObjectiveOnly=$reoptimizationObjectiveOnly",
            "reoptimizationBounds=$reoptimizationBounds",
            "reoptimizationConstraints=$reoptimizationConstraints",
            "structuredConflict=$conflictGraph",
            "nativeResume=$nativeResume",
            "fallback=$fallback"
        ).joinToString(";")
    }
}

/**
 * Reflective runtime probe of the JSCIP binding. No compile-time reference to the newer JSCIPOpt
 * APIs is made, so the same plugin code detects both a 1.0.1 binding and a legacy 1.0.0 binding. /
 * 对 JSCIP binding 的反射式运行时探测。代码不直接引用新版 JSCIPOpt API，因此同一份插件代码既能识别
 * 1.0.1 binding，也能识别 legacy 1.0.0 binding。
 */
internal object ScipBindingProbe {
    const val LEGACY_BINDING_VERSION = "1.0.0"
    private const val SCIP_CLASS = "jscip.Scip"

    private val reusableMethods = listOf(
        "freeTransform",
        "changeOrigVarLb",
        "changeOrigVarUb",
        "changeOrigVarObj",
        "changeOrigConsLhs",
        "changeOrigConsRhs",
        "changeOrigCoefLinear"
    )
    private val probingMethods = listOf(
        "startProbing",
        "endProbing",
        "newProbingNode",
        "backtrackProbing",
        "getProbingDepth",
        "chgVarLbProbing",
        "chgVarUbProbing",
        "fixVarProbing",
        "propagateProbing",
        "inProbing"
    )
    private val reoptimizationMethods = listOf(
        "enableReoptimization",
        "isReoptEnabled",
        "freeReoptSolve",
        "changeReoptVarObj",
        "getReoptSimilarity",
        "getNReoptRuns"
    )

    /** Probe the binding on the plugin's classpath. / 探测插件 classpath 上的 binding。 */
    fun current(): ScipBindingCapabilityAssessment {
        val loader = runCatching { Class.forName(SCIP_CLASS).classLoader }.getOrNull()
            ?: ScipBindingCapabilityAssessmentProvider::class.java.classLoader
        return assess(loader)
    }

    /** Probe a binding visible through the given class loader. / 通过给定 class loader 探测 binding。 */
    fun assess(loader: ClassLoader?): ScipBindingCapabilityAssessment {
        val scipClass = runCatching { Class.forName(SCIP_CLASS, false, loader) }.getOrNull()
        return assess(scipClass, loader)
    }

    /**
     * Probe a SCIP facade class; `null` or a stub class simulates an old/missing binding. /
     * 探测 SCIP facade 类；传入 `null` 或桩类可模拟旧版/缺失 binding。
     */
    fun assess(scipClass: Class<*>?, loader: ClassLoader?): ScipBindingCapabilityAssessment {
        val methodNames = scipClass?.methods?.mapTo(HashSet()) { it.name } ?: emptySet()
        fun hasClass(name: String): Boolean {
            return runCatching { Class.forName(name, false, loader) }.isSuccess
        }

        val declaredVersion = scipClass
            ?.let { clazz -> runCatching { clazz.getMethod("getBindingVersion").invoke(null) as? String }.getOrNull() }
            ?.takeUnless { it.isNullOrBlank() }
        val packageVersion = scipClass?.`package`?.implementationVersion?.takeUnless { it.isNullOrBlank() }
        val bindingVersion = when {
            declaredVersion != null -> "jscip-$declaredVersion"
            packageVersion != null -> "jscip-$packageVersion"
            scipClass != null -> "jscip-$LEGACY_BINDING_VERSION"
            else -> "jscip-unknown"
        }

        val reasons = ArrayList<String>()
        if (scipClass == null) {
            reasons += "jscip.Scip 不在运行时 classpath / jscip.Scip is not on the runtime classpath"
        } else if (declaredVersion == null) {
            reasons += "运行时 binding 未暴露 getBindingVersion；按 legacy $LEGACY_BINDING_VERSION 基线记录 / " +
                "runtime binding exposes no getBindingVersion; recorded with the legacy $LEGACY_BINDING_VERSION baseline"
        }

        val reusableOriginalModel = reusableMethods.all { it in methodNames } &&
            hasClass("jscip.ReusableOriginalModel")
        if (reusableOriginalModel) {
            reasons += "original-model reuse 可用：freeTransform + changeOrig* + ReusableOriginalModel（复用原问题，重编 transformed problem）/ " +
                "original-model reuse available: freeTransform + changeOrig* + ReusableOriginalModel (reuses the original problem, rebuilds the transformed problem)"
        } else {
            reasons += "未探测到 original-model reuse API；降级为完整 model-rebuild / " +
                "original-model reuse API not detected; degraded to full model-rebuild"
        }

        reasons += "不提供 solve 过程中的原地增量变量界更新；只支持 original-model reuse 或 objective-only reoptimization / " +
            "no in-place incremental bound mutation during solve; only original-model reuse or objective-only reoptimization is supported"

        val probing = probingMethods.all { it in methodNames } &&
            hasClass("jscip.ProbingSession") && hasClass("jscip.ProbingResult")
        if (probing) {
            reasons += "probing API 可用（start/new-node/backtrack/end/fix/propagate + ProbingSession/ProbingResult）；只用于传播/cutoff/候选证据，正式终态来自完整 solve / " +
                "probing API available (start/new-node/backtrack/end/fix/propagate + ProbingSession/ProbingResult); used only for propagation/cutoff/candidate evidence, terminal state comes from a full solve"
        } else {
            reasons += "未探测到 probing API；降级为 assumptions/shrink 与完整 rebuild / " +
                "probing API not detected; degraded to assumptions/shrink and full rebuild"
        }

        val reoptimizationDeclared = reoptimizationMethods.all { it in methodNames } &&
            hasClass("jscip.ReoptimizationCapability")
        var reoptimizationObjectiveOnly = false
        var reoptimizationBounds = false
        var reoptimizationConstraints = false
        if (reoptimizationDeclared && scipClass != null) {
            val declared = runCatching {
                scipClass.getMethod("reoptimizationCapabilities").invoke(null) as? Set<*>
            }.getOrNull()
            if (declared == null) {
                reasons += "reoptimization API 存在但无法读取 capability 声明；按不支持处理 / " +
                    "reoptimization API exists but its capability declaration is unreadable; treated as unsupported"
            } else {
                val names = declared.mapNotNullTo(HashSet()) { entry ->
                    (entry as? Enum<*>)?.name ?: entry?.toString()
                }
                reoptimizationObjectiveOnly = "ReoptimizationObjectiveOnly" in names
                reoptimizationBounds = "ReoptimizationBounds" in names
                reoptimizationConstraints = "ReoptimizationConstraints" in names
                reasons += "reoptimization 能力声明：objectiveOnly=$reoptimizationObjectiveOnly, bounds=$reoptimizationBounds, constraints=$reoptimizationConstraints；bounds/constraints 不支持时降级为 model-rebuild / " +
                    "reoptimization capabilities: objectiveOnly=$reoptimizationObjectiveOnly, bounds=$reoptimizationBounds, constraints=$reoptimizationConstraints; bounds/constraints fall back to model-rebuild"
            }
        } else {
            reasons += "未探测到 reoptimization API；降级为 rebuild / " +
                "reoptimization API not detected; degraded to rebuild"
        }

        val structuredConflictCandidates = methodNames.filter { name ->
            name.contains("Conflict", ignoreCase = true) &&
                !name.endsWith("ConflictVarLb") &&
                !name.endsWith("ConflictVarUb")
        }
        val conflictGraph = structuredConflictCandidates.isNotEmpty() &&
            (hasClass("jscip.ConflictResult") || hasClass("jscip.StructuredConflict"))
        reasons += "结构化 conflict 提取：RejectedByEvidence（公共 API 无稳定成员/来源/完整性快照；不解析日志或 DOT）；降级为 assumptions/shrink / " +
            "structured conflict extraction: RejectedByEvidence (no stable member/provenance/completeness snapshot in the public API; logs and DOT are not parsed); degraded to assumptions/shrink"

        val resumeCandidates = methodNames.filter { name ->
            name.contains("Checkpoint", ignoreCase = true) ||
                name.contains("Resume", ignoreCase = true) ||
                name.contains("RestoreTree", ignoreCase = true) ||
                name.contains("WriteTree", ignoreCase = true)
        }
        val nativeResume = resumeCandidates.isNotEmpty() &&
            (hasClass("jscip.ScipCheckpoint") || hasClass("jscip.Checkpoint"))
        reasons += "native checkpoint/resume：RejectedByUpstreamApi（SCIP 9.2.4 无公开 tree/cut pool/pseudocost/random state 导出导入）；降级为 portable checkpoint/rebuild / " +
            "native checkpoint/resume: RejectedByUpstreamApi (SCIP 9.2.4 has no public tree/cut-pool/pseudocost/random-state export/import); degraded to portable checkpoint/rebuild"

        return ScipBindingCapabilityAssessment(
            bindingVersion = bindingVersion,
            reusableOriginalModel = reusableOriginalModel,
            incrementalBoundUpdates = false,
            probing = probing,
            reoptimizationObjectiveOnly = reoptimizationObjectiveOnly,
            reoptimizationBounds = reoptimizationBounds,
            reoptimizationConstraints = reoptimizationConstraints,
            conflictGraph = conflictGraph,
            nativeResume = nativeResume,
            fallback = "model-rebuild",
            reasons = reasons
        )
    }
}

/**
 * 返回当前 binding 的事实能力，不把模型重建误报为原生增量能力。 /
 * Reports factual binding capabilities without presenting model rebuilds as native incremental support.
 */
object ScipBindingCapabilityAssessmentProvider {
    private val cached: ScipBindingCapabilityAssessment by lazy { ScipBindingProbe.current() }

    /** Assess the JSCIP API available to this plugin at runtime. / 评估插件运行时实际可用的 JSCIP API。 */
    fun current(): ScipBindingCapabilityAssessment {
        return cached
    }

    /** Probe a SCIP facade class; exposed for degradation tests. / 探测指定 SCIP facade 类；用于降级测试。 */
    fun assess(scipClass: Class<*>?, loader: ClassLoader?): ScipBindingCapabilityAssessment {
        return ScipBindingProbe.assess(scipClass, loader)
    }
}
