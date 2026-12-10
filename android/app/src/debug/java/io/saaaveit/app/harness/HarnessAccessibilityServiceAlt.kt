package io.saaaveit.app.harness

/**
 * Alternate component identity for the harness accessibility service.
 *
 * On the LG API 28 test device, reinstalling the debug APK while the primary
 * service is bound leaves a DEAD connection record in system_server that
 * blocks rebinds of the original component (only a reboot clears it). This
 * identical subclass is a fresh component the system will bind normally, so
 * the harness can fall back to it. Debug-only, like the primary.
 */
class HarnessAccessibilityServiceAlt : HarnessAccessibilityService()
