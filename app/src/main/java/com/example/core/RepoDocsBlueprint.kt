package com.example.core

/**
 * Categorized repository documentation, governance, SRE, QA, security, worldbuilding/cultivation,
 * legal, and .github/ workflow & template catalog ready to scaffold directly into Kestrel's
 * hierarchical FileTreeNavigator and Room workspace cache.
 */
enum class RepoDocCategory(val title: String, val summary: String) {
    GOVERNANCE(
        title = "Core Repository & Governance",
        summary = "README, VISION, MANIFESTO, CONTRIBUTING, CHANGELOG, GOVERNANCE, ROADMAP, DECISION_LOG"
    ),
    ARCHITECTURE(
        title = "Architecture & Engineering Specs",
        summary = "SYSTEM_DESIGN, DOMAIN_MODEL, API_SPEC, STATE_MACHINE, ADRs, RFCs, MODDING_API"
    ),
    SRE_DEVOPS(
        title = "SRE, DevOps & Operational Discipline",
        summary = "discipline.md, runbooks, playbooks, disaster_recovery, slo_sla_sli, monitoring, chaos"
    ),
    QA_VERIFICATION(
        title = "Quality Assurance & Verification",
        summary = "test_strategy, real-world QA, invariants, fuzz_testing, determinism_validation"
    ),
    SECURITY_CRYPTO(
        title = "Security, Threat Modeling & Crypto",
        summary = "SECURITY, THREAT_MODEL, ZERO_TRUST_POLICY, CRYPTOGRAPHY_SPEC, RBAC_MATRIX, SBOM"
    ),
    CULTIVATION_LORE(
        title = "Cultivation, Worldbuilding & Game Systems",
        summary = "Four-Path Cultivation, LORE, COSMOLOGY, REALMS_AND_TIERS, QI_ECONOMY, COMBAT_FORMULAS"
    ),
    LEGAL_COMPLIANCE(
        title = "Legal, Compliance & Trust",
        summary = "LEGAL, EULA, PRIVACY, TERMS, LICENSE, GDPR_COMPLIANCE, AI_USAGE_POLICY, ETHICS"
    ),
    GITHUB_CONFIG(
        title = "GitHub Templates, Config & Workflows",
        summary = ".github/CODEOWNERS, ISSUE_TEMPLATE/*, PULL_REQUEST_TEMPLATE/*, workflows/ci.yml"
    )
}

object RepoDocsBlueprint {

    private val categoryPaths: Map<RepoDocCategory, List<String>> = mapOf(
        RepoDocCategory.GOVERNANCE to listOf(
            "README.md",
            "VISION.md",
            "MANIFESTO.md",
            "PHILOSOPHY.md",
            "PRINCIPLES.md",
            "AUTHORS.md",
            "MAINTAINERS.md",
            "CREDITS.md",
            "ACKNOWLEDGMENTS.md",
            "CONTRIBUTING.md",
            "CHANGELOG.md",
            "GOVERNANCE.md",
            "ROADMAP.md",
            "SUPPORT.md",
            "CODE_OF_CONDUCT.md",
            "COMMUNITY_GUIDELINES.md",
            "ONBOARDING.md",
            "STYLE_GUIDE.md",
            "DOC_CONVENTIONS.md",
            "GLOSSARY.md",
            "FAQ.md",
            "RELEASE_NOTES.md",
            "MIGRATION.md",
            "DEPRECATION_POLICY.md",
            "UPGRADING.md",
            "DECISION_LOG.md",
            "COMMUNICATION_CHANNELS.md",
            "MEETING_NOTES.md",
            "RFC_PROCESS.md"
        ),
        RepoDocCategory.ARCHITECTURE to listOf(
            "ARCHITECTURE.md",
            "SYSTEM_DESIGN.md",
            "DOMAIN_MODEL.md",
            "DATA_DICTIONARY.md",
            "SCHEMA_EVOLUTION.md",
            "API_SPEC.md",
            "PROTOCOL_SPEC.md",
            "STATE_MACHINE.md",
            "EVENT_CATALOG.md",
            "EVENT_SCHEMA_REGISTRY.md",
            "CONCURRENCY_MODEL.md",
            "MEMORY_MANAGEMENT.md",
            "CACHING_STRATEGY.md",
            "NETWORK_TOPOLOGY.md",
            "STORAGE_ENGINE.md",
            "DEPENDENCY_POLICY.md",
            "dependency.md",
            "PERFORMANCE_BENCHMARKS.md",
            "TECH_DEBT.md",
            "SCALABILITY_MATRIX.md",
            "LOCAL_DEVELOPMENT.md",
            "DEBUGGING_GUIDE.md",
            "CLI_REFERENCE.md",
            "FEATURE_FLAGS.md",
            "BUILD_SYSTEM.md",
            "CODING_STANDARDS.md",
            "DATA_PIPELINE.md",
            "ANALYTICS_TAXONOMY.md",
            "RNG_AND_SEEDING.md",
            "SIMULATION_TICK_LOOP.md",
            "AI_BEHAVIOR_TREES.md",
            "PLUGIN_ARCHITECTURE.md",
            "MODDING_API.md",
            "docs/adr/0001-record-architecture-decisions.md",
            "docs/adr/TEMPLATE.md",
            "docs/rfcs/TEMPLATE.md"
        ),
        RepoDocCategory.SRE_DEVOPS to listOf(
            "discipline.md",
            "deployment validation.md",
            "monitoring.md",
            "backups.md",
            "environment hardening.md",
            "incident response.md",
            "runbooks.md",
            "playbooks.md",
            "disaster_recovery.md",
            "business_continuity.md",
            "slo_sla_sli.md",
            "error_budgets.md",
            "alerting_matrix.md",
            "on_call_rotation.md",
            "postmortem_template.md",
            "blameless_retrospective.md",
            "root_cause_analysis.md",
            "rollback_procedures.md",
            "zero_downtime_migrations.md",
            "canary_deployments.md",
            "chaos_engineering.md",
            "capacity_planning.md",
            "load_testing.md",
            "stress_testing.md",
            "observability_pipeline.md",
            "telemetry_spec.md",
            "log_aggregation.md",
            "tracing.md",
            "secrets_management.md",
            "key_rotation.md",
            "immutable_infrastructure.md",
            "cost_optimization.md"
        ),
        RepoDocCategory.QA_VERIFICATION to listOf(
            "real-world QA.md",
            "test_strategy.md",
            "test_harness.md",
            "edge_cases.md",
            "invariants.md",
            "regression_suite.md",
            "smoke_tests.md",
            "soak_testing.md",
            "fuzz_testing.md",
            "uat_checklist.md",
            "bug_triage_protocol.md",
            "severity_definitions.md",
            "compatibility_matrix.md",
            "accessibility_qa.md",
            "localization_qa.md",
            "determinism_validation.md"
        ),
        RepoDocCategory.SECURITY_CRYPTO to listOf(
            "SECURITY.md",
            "security_spec.md",
            "THREAT_MODEL.md",
            "ATTACK_SURFACE.md",
            "TRUST_BOUNDARIES.md",
            "ZERO_TRUST_POLICY.md",
            "VULNERABILITY_DISCLOSURE.md",
            "BUG_BOUNTY.md",
            "PENETRATION_TESTING.md",
            "CRYPTOGRAPHY_SPEC.md",
            "ACCESS_CONTROL.md",
            "RBAC_MATRIX.md",
            "AUTH_FLOWS.md",
            "AUDIT_LOGGING.md",
            "SUPPLY_CHAIN_SECURITY.md",
            "SBOM.md",
            "SANDBOXING.md",
            "DATA_CLASSIFICATION.md",
            "DATA_RETENTION.md",
            "INCIDENT_FORENSICS.md"
        ),
        RepoDocCategory.CULTIVATION_LORE to listOf(
            "Four-Path Cultivation.md",
            "LORE.md",
            "COSMOLOGY.md",
            "CREATION_MYTH.md",
            "TIMELINE_OF_ERAS.md",
            "WORLD_GEOGRAPHY.md",
            "REALMS_AND_TIERS.md",
            "BREAKTHROUGH_MECHANICS.md",
            "TRIBULATION_SYSTEM.md",
            "ASCENSION_PROTOCOL.md",
            "QI_ECONOMY.md",
            "MERIDIAN_SYSTEM.md",
            "SPIRIT_ROOTS.md",
            "SOUL_IMPRINTING.md",
            "MIND_DEMONS.md",
            "KARMA_AND_DAO.md",
            "HEAVENLY_LAWS.md",
            "BLOODLINE_INHERITANCE.md",
            "PHYSIQUES.md",
            "SECT_HIERARCHY.md",
            "FACTION_DIPLOMACY.md",
            "REPUTATION_SYSTEM.md",
            "ALCHEMY_AND_PILLS.md",
            "ARTIFACT_FORGING.md",
            "FORMATION_ARRAYS.md",
            "TALISMAN_INSCRIPTION.md",
            "BEAST_COMPENDIUM.md",
            "HERBOLOGY_INDEX.md",
            "RELICS_AND_TREASURES.md",
            "COMBAT_FORMULAS.md",
            "TECHNIQUE_SYNERGIES.md",
            "DAMAGE_TAXONOMY.md",
            "BALANCE_PHILOSOPHY.md",
            "AUCTION_HOUSE_MECHANICS.md",
            "SECLUSION_AND_MEDITATION.md",
            "DUAL_CULTIVATION_AND_BONDS.md",
            "DEMONIC_VS_RIGHTEOUS_PATHS.md",
            "FORBIDDEN_TECHNIQUES.md",
            "POCKET_REALMS_AND_GROTTOES.md",
            "CALAMITIES_AND_EXTINCTIONS.md",
            "LANGUAGE_AND_RUNES.md",
            "in-game-economy-marketplace.md"
        ),
        RepoDocCategory.LEGAL_COMPLIANCE to listOf(
            "LEGAL.md",
            "EULA.md",
            "PRIVACY.md",
            "TERMS.md",
            "LICENSE.md",
            "ACCEPTABLE_USE_POLICY.md",
            "COOKIE_POLICY.md",
            "DATA_PROCESSING_AGREEMENT.md",
            "GDPR_COMPLIANCE.md",
            "CCPA_COMPLIANCE.md",
            "EXPORT_COMPLIANCE.md",
            "PATENTS.md",
            "TRADEMARKS.md",
            "COPYRIGHT.md",
            "DMCA_POLICY.md",
            "THIRD_PARTY_NOTICES.md",
            "OPEN_SOURCE_LICENSES.md",
            "SUBPROCESSORS.md",
            "WAIVER.md",
            "ETHICS.md",
            "AI_USAGE_POLICY.md",
            "CONTENT_MODERATION_POLICY.md"
        ),
        RepoDocCategory.GITHUB_CONFIG to listOf(
            ".github/CODEOWNERS",
            ".github/CODE_OF_CONDUCT_ENFORCEMENT.md",
            ".github/FUNDING.yml",
            ".github/dependabot.yml",
            ".github/release.yml",
            ".github/ISSUE_TEMPLATE.md",
            ".github/ISSUE_TEMPLATE/config.yml",
            ".github/ISSUE_TEMPLATE/bug_report.md",
            ".github/ISSUE_TEMPLATE/feature_request.md",
            ".github/ISSUE_TEMPLATE/release_checklist.md",
            ".github/ISSUE_TEMPLATE/security_vulnerability.md",
            ".github/ISSUE_TEMPLATE/performance_regression.md",
            ".github/ISSUE_TEMPLATE/incident_report.md",
            ".github/ISSUE_TEMPLATE/lore_inconsistency.md",
            ".github/ISSUE_TEMPLATE/balance_feedback.md",
            ".github/ISSUE_TEMPLATE/tech_debt.md",
            ".github/ISSUE_TEMPLATE/documentation_gap.md",
            ".github/PULL_REQUEST_TEMPLATE.md",
            ".github/PULL_REQUEST_TEMPLATE/hotfix.md",
            ".github/PULL_REQUEST_TEMPLATE/breaking_change.md",
            ".github/PULL_REQUEST_TEMPLATE/architecture_change.md",
            ".github/PULL_REQUEST_TEMPLATE/lore_addition.md",
            ".github/DISCUSSION_TEMPLATE/announcements.yml",
            ".github/DISCUSSION_TEMPLATE/ideas.yml",
            ".github/DISCUSSION_TEMPLATE/q-and-a.yml",
            ".github/workflows/ci.yml",
            ".github/workflows/cd.yml",
            ".github/workflows/nightly_build.yml",
            ".github/workflows/security_audit.yml",
            ".github/workflows/lint_and_format.yml",
            ".github/workflows/release_drafter.yml",
            ".github/workflows/docs_deploy.yml",
            ".github/workflows/stale_issues.yml",
            ".editorconfig",
            ".gitattributes",
            ".gitignore",
            ".pre-commit-config.yaml",
            "Justfile"
        )
    )

    val totalCatalogCount: Int
        get() = categoryPaths.values.sumOf { it.size }

    fun countFor(category: RepoDocCategory): Int = categoryPaths[category]?.size ?: 0

data class RepoDocBlueprintFile(
    val path: String,
    val language: String,
    val content: String
)

    fun buildFilesForCategories(categories: Set<RepoDocCategory>): List<RepoDocBlueprintFile> {
        val selected = if (categories.isEmpty()) RepoDocCategory.entries.toSet() else categories
        val result = mutableListOf<RepoDocBlueprintFile>()
        selected.forEach { cat ->
            categoryPaths[cat].orEmpty().forEach { path ->
                val ext = when {
                    path.endsWith(".md") -> "md"
                    path.endsWith(".yml") || path.endsWith(".yaml") -> "yml"
                    path.endsWith("Justfile") -> "mk"
                    else -> "txt"
                }
                result.add(
                    RepoDocBlueprintFile(
                        path = path,
                        language = ext,
                        content = buildTemplateContent(path, cat)
                    )
                )
            }
        }
        return result
    }

    private fun buildTemplateContent(path: String, category: RepoDocCategory): String {
        return when (path) {
            "Four-Path Cultivation.md" -> """# Four-Path Cultivation System

## 1. Overview
The Four-Path Cultivation framework defines the four orthogonal progression pillars governing mortal-to-immortal ascension across deterministic simulation ticks.

## 2. The Four Paths

### 2.1 Qi & Meridian Path
- Primary resource: Ambient Spirit Qi refined through meridian nodes.
- Breakthrough gate: Core condensation purity and dantian capacity.
- Synergy: Amplifies formation arrays and elemental techniques.

### 2.2 Body Tempering Path
- Primary resource: Blood-essence vitality and celestial marrow refinement.
- Breakthrough gate: Tribulation lightning endurance threshold.
- Synergy: Unlocks heavy artifact wielding and physical damage mitigation.

### 2.3 Soul & Divine Sense Path
- Primary resource: Sea of Consciousness clarity and spirit imprints.
- Breakthrough gate: Mind Demon trial resolution without karma corruption.
- Synergy: Controls talisman inscription, alchemy flame precision, and domain projection.

### 2.4 Dao & Karma Path
- Primary resource: Comprehension fragments of Heavenly Laws.
- Breakthrough gate: Harmonizing righteous or demonic karma vows.
- Synergy: Modifies ascension protocol odds and sect diplomacy weight.

## 3. Deterministic Simulation Invariants
```kotlin
data class CultivationProgress(
    val qiRealm: Int,
    val bodyTier: Int,
    val soulDensity: Double,
    val daoComprehension: Double
) {
    fun compositePower(): Double {
        return (qiRealm * 1.4) + (bodyTier * 1.2) + (soulDensity * 2.1) + (daoComprehension * 3.0)
    }
}
```
"""
            "discipline.md" -> """# Operational Engineering Discipline

## 1. Zero-Regression Delivery Standard
Every change merged to `main` must pass deterministic unit tests, schema verification, and rollback rehearsal checks.

## 2. Production Readiness Checklist
- [ ] All SLOs, SLIs, and error budget burn alerts configured (`slo_sla_sli.md`).
- [ ] Zero-downtime migration verified with dual-read/dual-write rollback path.
- [ ] Threat model and trust boundaries reviewed (`THREAT_MODEL.md`).
- [ ] Runbook and escalation rotation linked in alerting rules (`runbooks.md`).

## 3. Incident Escalation Cadence
1. **SEV-1 (Critical)**: Immediate page, war room within 5 minutes, customer status update every 15 minutes.
2. **SEV-2 (High)**: Page primary on-call, mitigate within 30 minutes, blameless postmortem within 48 hours.
3. **SEV-3 (Medium)**: Triage next business day, track root cause in `TECH_DEBT.md`.

## 4. Review Sign-Off Policy
All high-risk diffs require dual approval from Code Owners and Security Reviewers before bottom-up merge.
"""
            ".github/CODEOWNERS" -> """# Default repository owners
* @core-maintainers

# Security, Cryptography & AuthZ
/SECURITY.md @security-team
/THREAT_MODEL.md @security-team
/ZERO_TRUST_POLICY.md @security-team
/.github/workflows/security_audit.yml @security-team

# Architecture & ADRs
/ARCHITECTURE.md @staff-architects
/SYSTEM_DESIGN.md @staff-architects
/docs/adr/ @staff-architects

# Worldbuilding & Cultivation Balance
/Four-Path* @design-council
/COMBAT_FORMULAS.md @balance-team
/QI_ECONOMY.md @economy-team
"""
            ".github/workflows/ci.yml" -> """name: Continuous Integration

on:
  push:
    branches: [main]
  pull_request:
    branches: [main]

jobs:
  verify:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Lint & Format Check
        run: echo "Running lint, AST diff invariants, and markdown link validation"
      - name: Deterministic Simulation & Unit Tests
        run: echo "Running deterministic seed tests and regression suite"
      - name: Security & SBOM Verification
        run: echo "Verifying signed commits and dependency SBOM"
"""
            "docs/adr/0001-record-architecture-decisions.md" -> """# ADR-0001: Record Architecture Decisions

## Status
Accepted

## Context
As the codebase scales across polyglot services, deterministic simulation engines, and security boundaries, implicit design decisions cause drift across contributors and AI agents.

## Decision
We will record all architecturally significant decisions in `docs/adr/` using immutable numbered Markdown records linked to stacked diffs.

## Consequences
- Every AI agent and engineer can query historical trade-offs via MCP memory tools.
- Superseded decisions remain traceable without losing audit lineage.
"""
            else -> {
                val cleanTitle = path.substringAfterLast('/')
                    .removeSuffix(".md")
                    .removeSuffix(".yml")
                    .replace("_", " ")
                    .replace("-", " ")
                if (path.endsWith(".yml") || path.endsWith(".yaml")) {
                    """# $path
# Category: ${category.title}
version: 1
managed_by: kestrel-forge
scope: "$cleanTitle"
rules:
  enforce_signed_commits: true
  require_ci_green: true
"""
                } else {
                    """# $cleanTitle

> **Domain**: ${category.title}  
> **Path**: `$path`  
> **Status**: Active Specification (Managed in Kestrel Forge)

## 1. Purpose & Scope
Defines authoritative standards, invariants, and review contracts for **$cleanTitle** within the repository.

## 2. Core Contracts & Guidelines
- Maintain deterministic, auditable changes traceable through stacked diffs.
- Align terminology with `GLOSSARY.md` and architectural constraints in `ARCHITECTURE.md`.
- Record material trade-offs in `DECISION_LOG.md` or `docs/adr/`.

## 3. Verification & Ownership
- Review cadence: Verified per release milestone and audited via `.github/workflows/ci.yml`.
- Related references: `discipline.md`, `SECURITY.md`, `SYSTEM_DESIGN.md`.
"""
                }
            }
        }
    }
}
