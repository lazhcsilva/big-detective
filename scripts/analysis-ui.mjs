import assert from 'node:assert/strict'
import { chromium } from 'playwright-core'
import { createRequire } from 'node:module'

const [, , origin, , frontend] = process.argv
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
  const requests = []
  const errors = []
  page.on('request', req => requests.push(req.url()))
  page.on('pageerror', e => errors.push(e.message))
  page.setDefaultTimeout(10000)
  const button = name => page.getByRole('button', { name, exact: true }).click()
  const visible = text => page.getByText(text, { exact: true }).first().waitFor()
  const checkWidth = async () => assert(await page.evaluate(() => document.body.scrollWidth <= innerWidth))
  await page.goto(url + '/investigacoes/33333333-3333-4333-8333-333333333333')
  await button('Anexar stack trace')
  await page.locator('.trace-input').fill([
    'java.lang.IllegalStateException: Falha de inicialização',
    '    at org.springframework.boot.SpringApplication.run(SpringApplication.java:37)',
    '    at java.base/java.lang.Thread.run(Thread.java:7)',
    '    Suppressed: java.io.IOException: Arquivo indisponível',
    '        ... 1 more',
    'Caused by: java.lang.NullPointerException: Configuração ausente',
    '    at br.com.bugdetective.BugDetectiveApplication.main(BugDetectiveApplication.java:10)',
    '    ... 2 more',
  ].join('\n'))
  await button('Salvar anexo')
  await button('Interpretar stack trace')
  await page.locator('.frame-card').first().waitFor()
  assert.equal(await page.locator('.frame-card').count(), 6)
  assert.equal(await page.locator('.node').count(), 3)
  await checkWidth()
  if (process.env.BD_CAPTURE) await page.screenshot({ path: process.env.BD_CAPTURE + '/analysis.png', fullPage: true })
  await button('Recolher IllegalStateException')
  assert.equal(await page.locator('.node').count(), 1)
  await button('Expandir IllegalStateException')
  await button('Ocultar frameworks')
  await visible('(4)')
  await page.getByLabel('Buscar classe ou método').fill('application.main')
  await visible('(1)')
  await button('Limpar filtros')
  await visible('(6)')
  await page.locator('.node-name').last().click()
  await visible('(3)')
  await button('Só aplicação')
  await visible('(1)')
  await page.locator('.frame-card summary').first().click()
  await button('Original · linha 7')
  await page.locator('mark').waitFor()
  assert.match(await page.locator('mark').innerText(), /BugDetectiveApplication/)
  await button('Análise')
  assert(!requests.some(s => s.includes('SourceEditor-')))
  await button('Ver código')
  await page.locator('.verified-line').first().waitFor()
  await page.locator('.view-lines').getByText(/SpringApplication.run/).first().waitFor()
  assert(requests.some(s => s.includes('SourceEditor-')))
  await page.locator('.monaco-editor .view-lines').first().click()
  await page.keyboard.press('Control+f')
  await page.locator('.monaco-editor .find-widget.visible').first().waitFor()
  await page.keyboard.press('Escape')
  if (process.env.BD_CAPTURE) await page.screenshot({ path: process.env.BD_CAPTURE + '/source.png', fullPage: true })
  await checkWidth()
  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(400)
  await checkWidth()
  await button('Análise')
  await checkWidth()
  if (process.env.BD_CAPTURE) await page.screenshot({ path: process.env.BD_CAPTURE + '/mobile.png', fullPage: true })
  const first = page.url()
  await button('Reprocessar')
  await page.waitForURL(u => u.href !== first)
  await button('Histórico')
  await page.locator('.analysis-history a').first().waitFor()
  assert.equal(await page.locator('.analysis-history a').count(), 2)
  await page.locator('.analysis-history a').last().click()
  await page.waitForURL(first)
  await page.getByRole('link', { name: 'Voltar à investigação' }).click()
  await page.getByRole('link', { name: 'Ver análise' }).waitFor()
  await button('Anexar stack trace')
  await page.locator('.trace-input').fill(`at java.util.Optional.orElseThrow(Optional.java:403)
at br.com.bugdetective.BugDetectiveApplication.main(BugDetectiveApplication.java:10)
12 hidden frames
at example.Service$$SpringCGLIB$$0.findById(<generated>:-1)
55 hidden frames`)
  await button('Salvar anexo')
  await button('Interpretar stack trace')
  await visible('Pilha sem cabeçalho de exceção')
  await page.getByText(/67 frames ocultos pela IDE/).waitFor()
  await page.locator('.frame-card').first().waitFor()
  assert.equal(await page.locator('.frame-card').count(), 3)
  await checkWidth()
  await page.getByRole('link', { name: 'Voltar à investigação' }).click()
  await button('Anexar stack trace')
  await page.locator('.trace-input').fill([
    'Thread [main] (Suspended)',
    'PedidoDAO.salvar(Pedido) line: 185',
    'br.com.bugdetective.BugDetectiveApplication.main(String[]) line: 10',
    'Integer.parseInt(String, int) line: not available',
  ].join('\n'))
  await button('Salvar anexo')
  await button('Interpretar stack trace')
  await visible('Pilha sem cabeçalho de exceção')
  await visible('PedidoDAO.salvar')
  await visible('PedidoDAO.java:185')
  assert.equal(await page.locator('.frame-card').count(), 3)
  await page.locator('.frame-card summary').first().click()
  await page.locator('.frame-card').filter({ hasText: 'PedidoDAO.salvar' }).getByText(/Classe sem pacote/).waitFor()
  await checkWidth()
  await page.locator('.frame-card summary').nth(1).click()
  await button('Ver código')
  await page.locator('.verified-line').first().waitFor()
  await button('Análise')
  await button('Original · linha 3')
  assert.match(await page.locator('mark').innerText(), /main.*line: 10/)
  await page.getByRole('link', { name: 'Voltar à investigação' }).click()
  await button('Anexar stack trace')
  await page.locator('.trace-input').fill([
    '10:22:33,120 ERROR [org.jboss.as.ejb3.invocation] (default task-1) WFLYEJB0034: Falha: javax.ejb.EJBException: teste',
    '    at deployment.demo-1.0.ear.app.war//br.com.bugdetective.BugDetectiveApplication.main(BugDetectiveApplication.java:10)',
    '    at org.jboss.as.ejb3@26.1.3.Final//org.jboss.as.ejb3.tx.CMTTxInterceptor.processInvocation(CMTTxInterceptor.java:14)',
    '    at javax.faces.webapp.FacesServlet.service(FacesServlet.java:38)',
    '    at jakarta.persistence.EntityManager.flush(Unknown Source)',
    '    at br.com.bugdetective.Pedido$Proxy$_$$_WeldClientProxy.salvar(Unknown Source)',
    '10:22:33,122 ERROR [org.jboss.as.ejb3.invocation] (default task-2) java.lang.Error: outro',
    '    at exemplo.Outra.run(Outra.java:2)',
  ].join('\n'))
  await button('Salvar anexo')
  await button('Interpretar stack trace')
  await page.getByRole('heading', { name: 'EJBException', exact: true }).waitFor()
  await page.locator('.frame-card').first().waitFor()
  assert.equal(await page.locator('.frame-card').count(), 5)
  assert.equal(await page.locator('.frame-card .FRAMEWORK').count(), 3)
  await page.locator('.frame-card summary').nth(1).click()
  await visible('org.jboss.as.ejb3@26.1.3.Final')
  await button('Ocultar frameworks')
  await visible('(2)')
  await page.locator('.frame-card summary').last().click()
  await visible('Proxy ou subclasse do Weld (CDI)')
  await button('Só aplicação')
  await visible('(1)')
  assert.equal(await page.locator('.frame-card .APPLICATION').count(), 1)
  await page.locator('.frame-card summary').first().click()
  await visible('deployment.demo-1.0.ear.app.war')
  await checkWidth()
  await button('Ver código')
  await page.locator('.verified-line').first().waitFor()
  await button('Análise')
  await page.locator('.analysis-warnings summary').click()
  await button('Linha 7 · Outro evento de log encontrado. Anexe o próximo evento separadamente.')
  assert.match(await page.locator('mark').innerText(), /default task-2/)
  await page.getByRole('link', { name: 'Voltar à investigação' }).click()
  await button('Anexar stack trace')
  await page.locator('.trace-input').fill('sem estrutura')
  await button('Salvar anexo')
  await button('Interpretar stack trace')
  await visible('Formato não reconhecido')
  await button('Linha 1 · Nenhuma exceção identificada')
  await visible('sem estrutura')
  await checkWidth()
  await page.getByRole('link', { name: 'Voltar à investigação' }).click()
  await button('Iniciar')
  await button('Confirmar')
  await button('Concluir')
  await button('Confirmar')
  await visible('Concluída')
  await page.getByRole('link', { name: 'Ver análise' }).last().click()
  await page.locator('.frame-card').first().waitFor()
  assert.equal(await page.getByText('Reprocessar').count(), 0)
  await checkWidth()
  assert.deepEqual(errors, [])
  assert.deepEqual(requests.filter(s => /^https?:/.test(s) && !s.startsWith(url + '/')), [])
  console.log('Análise, filtros, histórico, original, Monaco local, estados e responsividade validados.')
} finally {
  await browser?.close()
  await server.close()
}
