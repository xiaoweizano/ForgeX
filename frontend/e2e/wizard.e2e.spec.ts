import { expect, test } from '@playwright/test'

/**
 * Acceptance E2E (TESTING_ACCEPTANCE §1): the complete browser wizard from template selection
 * through artifact download. Assumes an empty catalog apart from the built-in packages, matching
 * a freshly seeded instance.
 */
test('complete wizard walk from template selection to artifact download', async ({ page }) => {
  await page.goto('/create')
  await page.waitForSelector('.template-card')
  await expect(page.locator('.step-list')).toContainText('Project type')

  // Step 1: project type
  await page.locator('.template-card', { hasText: 'Spring Boot Web' }).first().click()
  await clickContinue(page)

  // Step 2: metadata
  await page.locator('input[placeholder="demo-service"]').fill('e2e-service')
  await page.locator('input[placeholder="Demo Service"]').fill('E2E Service')
  await page.locator('input[placeholder="com.example.demo"]').fill('com.acme.e2e')
  await clickContinue(page)

  // Step 3: runtime & build (pins are rendered from the compatibility catalog)
  await expect(page.locator('.pin-grid')).toContainText('maven')
  await clickContinue(page)

  // Steps 4-7: no extra capabilities for this run
  await clickContinue(page) // infrastructure
  await clickContinue(page) // capabilities
  await clickContinue(page) // providers
  await clickContinue(page) // configuration

  // Step 8: resolver review — the unverified-family warning must be visible and acknowledged
  await expect(page.locator('.resolver-report')).toContainText('COMPATIBILITY_UNVERIFIED')
  const ack = page.locator('input[type="checkbox"]').first()
  if (await ack.count()) {
    await ack.check()
  }
  await clickContinue(page) // preview
  await expect(page.locator('.plan-meta')).toContainText('Plan hash')
  await clickContinue(page) // generate

  // Step 10: generate and wait for the artifact
  await page.getByRole('button', { name: 'Generate project' }).click()
  const download = page.locator('.download-link')
  await expect(download).toContainText('.zip', { timeout: 30_000 })
  await expect(page.locator('.result-head')).toContainText('COMPLETED')

  // The artifact is downloadable through the API.
  const href = await download.getAttribute('href')
  expect(href).toContain('/api/v1/generations/')
})

test('capability selection and provider assignment flow into the generated project', async ({
  page,
}) => {
  await page.goto('/create')
  await page.waitForSelector('.template-card')
  await page.locator('.template-card', { hasText: 'Spring Boot Web' }).first().click()
  await clickContinue(page)
  await page.locator('input[placeholder="demo-service"]').fill('auth-e2e')
  await page.locator('input[placeholder="Demo Service"]').fill('Auth E2E')
  await page.locator('input[placeholder="com.example.demo"]').fill('com.acme.authe2e')
  await clickContinue(page) // runtime
  await clickContinue(page) // → infrastructure (stays here; continue leads to capabilities)
  await clickContinue(page) // → capabilities

  // Capabilities: select authentication (built-in Sa-Token provider implements it).
  await expect(page.locator('.step-title')).toHaveText('Capabilities')
  const authentication = page.getByRole('checkbox', {
    name: 'Select capability Authentication',
    exact: true,
  })
  await expect(authentication).toBeVisible({ timeout: 15_000 })
  await authentication.check()
  await expect(page.locator('.capability-row.selected')).toHaveCount(1)
  await clickContinue(page) // providers

  // Providers: the built-in Sa-Token provider is offered and selected as primary.
  const saToken = page
    .locator('.provider-row', { hasText: 'Sa-Token' })
    .first()
    .locator('input[type="radio"]')
  await expect(saToken).toBeVisible({ timeout: 15_000 })
  await saToken.check()
  await expect(page.locator('.provider-row.selected').first()).toContainText('Sa-Token')
  await clickContinue(page) // configuration
  // The provider's schema-driven configuration form is rendered (token name, timeouts…).
  await expect(page.locator('.config-form')).toContainText('Token Name')
  await clickContinue(page) // review

  // Review: capability listed as provider-backed and the plan carries the provider.
  await expect(page.locator('.resolver-report')).toContainText('COMPATIBILITY_UNVERIFIED')
  await expect(page.locator('.capability-plan')).toContainText('authentication')
  await acknowledgeWarnings(page)
  await clickContinue(page) // preview
  await expect(page.locator('.plan-meta')).toContainText('Plan hash')
  await clickContinue(page) // generate

  await page.getByRole('button', { name: 'Generate project' }).click()
  await expect(page.locator('.result-head')).toContainText('COMPLETED', { timeout: 30_000 })
  // The preview lists the provider-contributed source file.
  await expect(page.locator('.file-list')).toContainText('SaTokenAuthenticationConfig.java')
})

async function acknowledgeWarnings(page: import('@playwright/test').Page) {
  const ack = page.locator('.ack input[type="checkbox"]')
  const count = await ack.count()
  for (let index = 0; index < count; index++) {
    await ack.nth(index).check()
  }
}

async function clickContinue(page: import('@playwright/test').Page) {
  await page.getByRole('button', { name: 'Continue' }).click()
  await page.waitForTimeout(300)
}
