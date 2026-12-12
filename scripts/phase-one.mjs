// Execute com validate-phase-one.py, que provisiona os serviços isolados.
import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'
import { createRequire } from 'node:module'

const [, , origin, fixture, frontend] = process.argv
const resolve = createRequire(frontend + '/package.json').resolve
const { preview } = await import(resolve('vite'))
const server = await preview({
  root: frontend, envFile: false, configFile: false,
  preview: { host: '127.0.0.1', port: 0, proxy: { '/api': origin, '/actuator': origin } },
})
const url = 'http://127.0.0.1:' + server.httpServer.address().port
let browser
try {
  browser = await chromium.launch({ channel: 'chrome', chromiumSandbox: true })
  const page = await browser.newPage({ viewport: { width: 1366, height: 900 } })
  page.setDefaultTimeout(8000)
  const button = name => page.getByRole('button', { name, exact: true }).click()
  const field = name => page.locator('dialog [name="' + name + '"]')
  const visible = text => page.getByText(text, { exact: true }).first().waitFor()
  const checkWidth = async () => assert(await page.evaluate(() => document.body.scrollWidth <= innerWidth))
  const docs = await (await page.request.get(origin + '/v3/api-docs')).json()
  const routes = Object.entries(docs.paths).flatMap(([path, ops]) => Object.keys(ops)
    .filter(op => ['get','put','delete','patch','post'].includes(op)).map(op => op + ' ' + path))
  console.log('OpenAPI', routes.length, routes)
  assert(routes.includes('get /api/v1/dashboard'))
  assert.equal((await page.request.post(url + '/api/v1/projects', { data: {} })).status(), 403)
  await page.goto(url + '/dashboard')
  await visible('Nenhuma investigação criada')
  await checkWidth()
  await page.goto(url + '/projetos')
  await button('Novo projeto')
  await field('name').fill('Projeto de teste')
  await field('sourcePath').fill(fixture)
  await button('Cadastrar projeto')
  await button('Nova versão')
  await field('revision').fill('v1')
  await button('Cadastrar versão')
  await visible('Versão cadastrada.')
  await checkWidth()
  console.log('Projeto e revisão manual criados')
  for (const width of [1366, 390]) {
    const title = 'Falha ' + width
    await page.setViewportSize({ width, height: 900 })
    await page.goto(url + '/investigacoes')
    await button('Nova investigação')
    const selects = page.locator('dialog select')
    await selects.first().selectOption({ label: 'Projeto de teste' })
    await selects.last().selectOption({ label: 'v1' })
    await field('title').fill(title)
    await field('description').fill('Teste de integração')
    await checkWidth()
    await button('Criar investigação')
    await page.getByRole('heading', { name: title }).waitFor()
    await button('Iniciar')
    await button('Confirmar')
    await visible('Em andamento')
    if (width === 1366) {
      await button('Anexar stack trace')
      await page.locator('.trace-input').fill('Exceção\npassword=exemplo\n\tat app.Item.run(Item.java:7)')
      await button('Salvar anexo')
      await page.locator('.trace-row').click()
      assert.equal(await page.locator('pre').textContent(), 'Exceção\n***\n\tat app.Item.run(Item.java:7)')
      await page.keyboard.press('Escape')
    } else {
      await visible('Nenhum stack trace anexado.')
    }
    await button('Concluir')
    await button('Confirmar')
    await visible('Concluída')
    await checkWidth()
    await page.goto(url + '/dashboard')
    await page.getByRole('link', { name: title, exact: true }).click()
    await visible('Concluída')
    await checkWidth()
    console.log('Fluxo concluído em', width)
  }
  const data = await (await page.request.get(url + '/api/v1/dashboard')).json()
  assert.equal(data.activeProjects, 1)
  assert.equal(data.investigations.completed, 2)
  console.log('Dashboard validado')
} finally {
  await browser?.close()
  await server.close()
}
