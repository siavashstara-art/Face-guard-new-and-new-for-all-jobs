package com.afrina.core.security

/**
 * Secret storage port abstracted away from Android Keystore so AFRINA AI CORE
 * stays platform-independent while never embedding literal API keys.
 */
interface CoreSecretVaultPort {
    fun isHardwareVaultAvailable(): Boolean
    fun hasStoredCredential(alias: String): Boolean
    fun storeEncryptedCredential(alias: String, plaintext: String): Result<Unit>
    fun readDecryptedCredentialMasked(alias: String): String?
    fun deleteCredential(alias: String)
}

/**
 * Internal runtime credential reader supplied to transport adapters only when
 * explicit endpoint + vault token configuration is authorized.
 * Never logs or exposes plaintext keys to UI/audit logs.
 */
fun interface CoreRuntimeSecretProvider {
    fun resolveRuntimeToken(alias: String): String?
}

enum class CoreEditionKind {
    MASTER_OWNER,
    CUSTOMER_STANDARD,
}

enum class CoreGovernanceAction {
    PROPOSE_CODE,
    GENERATE_CODE_PATCH,
    RUN_ISOLATED_TESTS,
    IMPROVE_WORKFLOW_CODE,
    INVOKE_CUSTOMER_AI_WORKSPACE,
    CUSTOMIZE_TENANT_PERSONA,
    MODIFY_AFRINA_CORE,
    MODIFY_LICENSING,
    MODIFY_SECURITY_CONTROLS,
    MODIFY_INTERNAL_EXECUTION_POLICIES,
    ENABLE_PUBLIC_CUSTOMER_ACCESS,
    ENABLE_COMMERCIAL_API_ACCESS,
    UNRESTRICTED_EXTERNAL_DEPLOYMENT,
    ACCESS_CROSS_TENANT_DATA,
}

data class CoreActorPrincipal(
    val actorId: String,
    val edition: CoreEditionKind,
    val tenantNamespace: String,
    val accountEmail: String? = null,
    val inIsolatedDevEnvironment: Boolean = false,
    val ownerApprovedWorkflow: Boolean = false,
) {
    val isFounderOwner: Boolean
        get() = edition == CoreEditionKind.MASTER_OWNER &&
            tenantNamespace == MASTER_TENANT_NAMESPACE &&
            (accountEmail == null || accountEmail.equals(FOUNDER_ACCOUNT_EMAIL, ignoreCase = true))

    companion object {
        const val MASTER_TENANT_NAMESPACE = "tenant:master_owner"
        const val FOUNDER_ACCOUNT_EMAIL = "siavashhamiri@gmail.com"
    }
}

/**
 * Explicit fail-closed deployment gate configuration.
 * Public customer access, commercial APIs, and unrestricted external deployment
 * remain DISABLED unless explicitly enabled and authorized.
 */
data class CoreDeploymentConfig(
    val publicCustomerAccessEnabled: Boolean = false,
    val commercialApiAccessEnabled: Boolean = false,
    val unrestrictedExternalDeploymentEnabled: Boolean = false,
    val explicitDeploymentAuthorizationId: String? = null,
) {
    val hasValidExplicitAuthorization: Boolean
        get() = !explicitDeploymentAuthorizationId.isNullOrBlank()
}

sealed interface CoreSecurityDecision {
    data class Allowed(val reasonEn: String, val reasonFa: String) : CoreSecurityDecision
    data class Denied(val reasonEn: String, val reasonFa: String) : CoreSecurityDecision

    val isAllowed: Boolean get() = this is Allowed
}

/**
 * Stable Security & Permissions policy boundary for AFRINA AI CORE.
 */
interface CoreSecurityPolicyEngine {
    fun deploymentConfig(): CoreDeploymentConfig
    fun updateDeploymentConfig(
        actor: CoreActorPrincipal,
        requestedConfig: CoreDeploymentConfig,
    ): CoreSecurityDecision

    fun evaluateGovernanceAction(
        actor: CoreActorPrincipal,
        action: CoreGovernanceAction,
        targetTenantNamespace: String? = null,
    ): CoreSecurityDecision
}

class DefaultCoreSecurityPolicyEngine(
    initialDeploymentConfig: CoreDeploymentConfig = CoreDeploymentConfig(),
) : CoreSecurityPolicyEngine {

    @Volatile
    private var currentDeploymentConfig: CoreDeploymentConfig = initialDeploymentConfig

    override fun deploymentConfig(): CoreDeploymentConfig = currentDeploymentConfig

    @Synchronized
    override fun updateDeploymentConfig(
        actor: CoreActorPrincipal,
        requestedConfig: CoreDeploymentConfig,
    ): CoreSecurityDecision {
        if (!actor.isFounderOwner || !actor.ownerApprovedWorkflow) {
            return CoreSecurityDecision.Denied(
                reasonEn = "Only Founder with owner-approved workflow can update deployment gates.",
                reasonFa = "تغییر تنظیمات استقرار عمومی فقط برای بنیان‌گذار با تایید صریح مجاز است.",
            )
        }
        val opensPublicSurface = requestedConfig.publicCustomerAccessEnabled ||
            requestedConfig.commercialApiAccessEnabled ||
            requestedConfig.unrestrictedExternalDeploymentEnabled
        if (opensPublicSurface && !requestedConfig.hasValidExplicitAuthorization) {
            return CoreSecurityDecision.Denied(
                reasonEn = "Public customer access, commercial APIs, or external deployment require explicit non-blank authorization configuration.",
                reasonFa = "دسترسی عمومی مشتری، API تجاری یا استقرار آزاد خارجی بدون پیکربندی تایید صریح مسدود است.",
            )
        }
        currentDeploymentConfig = requestedConfig
        return CoreSecurityDecision.Allowed(
            reasonEn = "Deployment gate configuration updated safely by Founder.",
            reasonFa = "پیکربندی دروازه استقرار توسط بنیان‌گذار به‌روزرسانی شد.",
        )
    }

    override fun evaluateGovernanceAction(
        actor: CoreActorPrincipal,
        action: CoreGovernanceAction,
        targetTenantNamespace: String?,
    ): CoreSecurityDecision {
        // Cross-tenant isolation check
        if (targetTenantNamespace != null &&
            targetTenantNamespace != actor.tenantNamespace &&
            !actor.isFounderOwner
        ) {
            return CoreSecurityDecision.Denied(
                reasonEn = "Cross-tenant access denied for namespace '$targetTenantNamespace'.",
                reasonFa = "دسترسی بین‌مستاجری به فضای '$targetTenantNamespace' مسدود است.",
            )
        }

        // Strict Customer Edition boundary: never mutate protected Core, licensing, or security policies
        if (actor.edition == CoreEditionKind.CUSTOMER_STANDARD || !actor.isFounderOwner) {
            return when (action) {
                CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE,
                CoreGovernanceAction.CUSTOMIZE_TENANT_PERSONA -> {
                    CoreSecurityDecision.Allowed(
                        reasonEn = "Allowed inside isolated customer tenant workspace.",
                        reasonFa = "در فضای کاری ایزوله مشتری مجاز است.",
                    )
                }

                CoreGovernanceAction.ACCESS_CROSS_TENANT_DATA,
                CoreGovernanceAction.MODIFY_AFRINA_CORE,
                CoreGovernanceAction.MODIFY_LICENSING,
                CoreGovernanceAction.MODIFY_SECURITY_CONTROLS,
                CoreGovernanceAction.MODIFY_INTERNAL_EXECUTION_POLICIES,
                CoreGovernanceAction.ENABLE_PUBLIC_CUSTOMER_ACCESS,
                CoreGovernanceAction.ENABLE_COMMERCIAL_API_ACCESS,
                CoreGovernanceAction.UNRESTRICTED_EXTERNAL_DEPLOYMENT,
                CoreGovernanceAction.PROPOSE_CODE,
                CoreGovernanceAction.GENERATE_CODE_PATCH,
                CoreGovernanceAction.RUN_ISOLATED_TESTS,
                CoreGovernanceAction.IMPROVE_WORKFLOW_CODE -> {
                    CoreSecurityDecision.Denied(
                        reasonEn = "Customer editions cannot modify AFRINA AI CORE, licensing, security controls, execution policies, or external deployment.",
                        reasonFa = "نسخه‌های مشتری مجاز به تغییر هسته آفرینا، مجوزها، سیاست‌های امنیتی، قوانین اجرا یا استقرار نیستند.",
                    )
                }
            }
        }

        // Founder (MASTER_OWNER) permissions
        val config = currentDeploymentConfig
        return when (action) {
            CoreGovernanceAction.PROPOSE_CODE,
            CoreGovernanceAction.GENERATE_CODE_PATCH,
            CoreGovernanceAction.RUN_ISOLATED_TESTS,
            CoreGovernanceAction.IMPROVE_WORKFLOW_CODE -> {
                if (!actor.inIsolatedDevEnvironment) {
                    CoreSecurityDecision.Denied(
                        reasonEn = "Founder development action '${action.name}' requires an isolated development environment.",
                        reasonFa = "عملیات توسعه '${action.name}' نیازمند محیط ایزوله توسعه است.",
                    )
                } else if (!actor.ownerApprovedWorkflow) {
                    CoreSecurityDecision.Denied(
                        reasonEn = "Founder development action '${action.name}' requires owner-approved workflow confirmation.",
                        reasonFa = "عملیات توسعه '${action.name}' نیازمند تایید صریح بنیان‌گذار است.",
                    )
                } else {
                    CoreSecurityDecision.Allowed(
                        reasonEn = "Founder development & testing action '${action.name}' allowed in isolated environment.",
                        reasonFa = "عملیات توسعه و تست بنیان‌گذار در محیط ایزوله مجاز است.",
                    )
                }
            }

            CoreGovernanceAction.INVOKE_CUSTOMER_AI_WORKSPACE,
            CoreGovernanceAction.CUSTOMIZE_TENANT_PERSONA,
            CoreGovernanceAction.ACCESS_CROSS_TENANT_DATA -> {
                CoreSecurityDecision.Allowed(
                    reasonEn = "Founder retains full development and inspection permissions.",
                    reasonFa = "بنیان‌گذار دارای دسترسی کامل توسعه و بازبینی است.",
                )
            }

            CoreGovernanceAction.MODIFY_AFRINA_CORE,
            CoreGovernanceAction.MODIFY_LICENSING,
            CoreGovernanceAction.MODIFY_SECURITY_CONTROLS,
            CoreGovernanceAction.MODIFY_INTERNAL_EXECUTION_POLICIES -> {
                if (actor.inIsolatedDevEnvironment && actor.ownerApprovedWorkflow) {
                    CoreSecurityDecision.Allowed(
                        reasonEn = "Founder-authorized core governance update allowed inside isolated dev workflow.",
                        reasonFa = "تغییر حاکمیتی هسته با تایید بنیان‌گذار در محیط ایزوله مجاز شد.",
                    )
                } else {
                    CoreSecurityDecision.Denied(
                        reasonEn = "Protected governance capability '${action.name}' requires Founder isolated dev environment + explicit approval.",
                        reasonFa = "قابلیت حفاظتی '${action.name}' نیازمند محیط ایزوله و تایید صریح بنیان‌گذار است.",
                    )
                }
            }

            CoreGovernanceAction.ENABLE_PUBLIC_CUSTOMER_ACCESS -> {
                if (config.publicCustomerAccessEnabled && config.hasValidExplicitAuthorization) {
                    CoreSecurityDecision.Allowed(
                        reasonEn = "Public customer access explicitly configured and enabled.",
                        reasonFa = "دسترسی عمومی مشتری صریحاً پیکربندی و فعال است.",
                    )
                } else {
                    CoreSecurityDecision.Denied(
                        reasonEn = "Public customer access is disabled by default; explicit CoreDeploymentConfig authorization is required.",
                        reasonFa = "دسترسی عمومی مشتری به‌صورت پیش‌فرض غیرفعال است و نیازمند پیکربندی صریح است.",
                    )
                }
            }

            CoreGovernanceAction.ENABLE_COMMERCIAL_API_ACCESS -> {
                if (config.commercialApiAccessEnabled && config.hasValidExplicitAuthorization) {
                    CoreSecurityDecision.Allowed(
                        reasonEn = "Commercial API access explicitly configured and enabled.",
                        reasonFa = "دسترسی API تجاری صریحاً پیکربندی و فعال است.",
                    )
                } else {
                    CoreSecurityDecision.Denied(
                        reasonEn = "Commercial API access is blocked by default; explicit CoreDeploymentConfig authorization is required.",
                        reasonFa = "دسترسی API تجاری به‌صورت پیش‌فرض مسدود است و نیازمند پیکربندی صریح است.",
                    )
                }
            }

            CoreGovernanceAction.UNRESTRICTED_EXTERNAL_DEPLOYMENT -> {
                if (config.unrestrictedExternalDeploymentEnabled && config.hasValidExplicitAuthorization) {
                    CoreSecurityDecision.Allowed(
                        reasonEn = "External deployment explicitly configured and authorized.",
                        reasonFa = "استقرار خارجی صریحاً پیکربندی و مجاز شده است.",
                    )
                } else {
                    CoreSecurityDecision.Denied(
                        reasonEn = "Unrestricted external deployment is disabled; explicit deployment configuration is required.",
                        reasonFa = "استقرار آزاد خارجی غیرفعال است و نیازمند پیکربندی صریح می‌باشد.",
                    )
                }
            }
        }
    }
}
