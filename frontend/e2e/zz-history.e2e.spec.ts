import { expect, test } from '@playwright/test'

/**
 * Generation history regression (V1.2): the history page lists the jobs the wizard scenarios
 * created, the detail panel drives the two-phase regeneration (preview diff → confirm), and the
 * confirmed regeneration produces a fresh COMPLETED job. Runs after wizard.e2e.spec.ts so the
 * seeded jobs exist.
 */
test('history search, detail and regeneration flow', async ({ page }) => {
  await page.goto('/history')
  await page.waitForSelector('.job-table tbody tr')
  const rowsBefore = await page.locator('.job-table tbody tr').count()
  expect(rowsBefore).toBeGreaterThan(0)

  // Free-text search narrows the list to matching artifact ids.
  await page.locator('input[aria-label="Search generation history"]').fill('e2e-service')
  await page.getByRole('button', { name: 'Search' }).click()
  await expect(page.locator('.job-table tbody tr')).toHaveCount(1)
  await expect(page.locator('.job-table tbody tr').first()).toContainText('e2e-service')

  // Open the detail panel and drive the regeneration preview.
  await page.locator('.job-table tbody tr').first().click()
  await expect(page.locator('.detail-panel')).toContainText('Plan hash')

  await page.getByRole('button', { name: 'Preview regeneration' }).click()
  await expect(page.locator('.detail-panel')).toContainText('The regeneration resolves to the same plan.')

  // Confirmation executes and selects the fresh job, which completes synchronously.
  await page.getByRole('button', { name: 'Confirm regenerate' }).click()
  await expect(page.locator('.detail-panel .detail-header')).toContainText('COMPLETED', {
    timeout: 30_000,
  })

  // The regenerated job is a new row in the history (poll: the list reloads asynchronously).
  await page.locator('input[aria-label="Search generation history"]').fill('')
  await page.getByRole('button', { name: 'Search' }).click()
  await expect
    .poll(async () => page.locator('.job-table tbody tr').count(), { timeout: 15_000 })
    .toBe(rowsBefore + 1)
})
