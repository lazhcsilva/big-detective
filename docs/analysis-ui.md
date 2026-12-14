# Análise visual • etapa 2.11

Em **Investigações**, abra uma investigação ativa e anexe um stack trace autorizado. Use **Interpretar stack trace** junto ao anexo. Para anexos já processados, **Ver análise** abre o resultado mais recente. A página pode ser reaberta diretamente pelo endereço da análise.

- **Histórico** permite selecionar um resultado anterior. **Reprocessar** solicita uma nova interpretação. Em caso de falha, a repetição pelo mesmo botão usa a chave da tentativa original enquanto o componente permanece aberto. Projetos arquivados e investigações encerradas ficam em modo de consulta.
- **Análise** mostra a causa mais profunda registrada, revisão, versão do parser e contagens. Expanda ou recolha ramos da cadeia. Selecione o nome de uma exceção para consultar seus frames. A causa mais profunda não comprova o motivo da falha.
- **Frames** aceita busca por classe e método, filtros de categoria e prioridade, opção de ocultar frameworks e paginação. Expanda uma linha para consultar justificativas e referências. Os identificadores originais permanecem estáveis.
- **Original** mostra o anexo tratado. Acesse a linha de uma exceção, frame ou aviso para destacá-la. Uma chamada reconstruída permite consultar tanto a linha explícita quanto a abreviação.
- **Ver código** aparece em referências RESOLVED de projetos ativos. O servidor revalida o acesso. O Monaco carrega localmente, em modo somente leitura, com sintaxe Java, indicação da revisão e destaque da linha. Clique no editor e use Ctrl+F para buscar. O arquivo sai da tela ao trocar de aba. A interface não mantém o texto do código no armazenamento local.

## Exemplo para o próprio Bug Detective

Use apenas um projeto autorizado e uma versão criada por **Usar Git**. Confirme que a linha 10 de BugDetectiveApplication.java existe nessa revisão. Em **Projetos → Editar**, informe `br.com.bugdetective` em **Pacotes da aplicação** e salve. Para conferir o editor, interprete ou reprocesse o exemplo sintético abaixo.

```text
java.lang.IllegalStateException: Falha de inicialização
    at org.springframework.boot.SpringApplication.run(SpringApplication.java:37)
    at java.base/java.lang.Thread.run(Thread.java:7)
    Suppressed: java.io.IOException: Arquivo indisponível
        ... 1 more
Caused by: java.lang.NullPointerException: Configuração ausente
    at br.com.bugdetective.BugDetectiveApplication.main(BugDetectiveApplication.java:10)
    ... 2 more
```

O exemplo exercita três exceções, seis frames e uma referência da aplicação. Selecione **Só aplicação**, expanda o frame 4 e abra **Ver código**. Este é um exemplo de navegação sem relação com um erro real. Rótulos manuais sem revisão Git confirmada não habilitam o editor. Consulte os [limites de resolução](source-resolution.md) e o [contrato HTTP](analysis-api.md).

## Testes

Com os builds de backend e frontend prontos, Node 22, Chrome e Docker disponíveis, execute `python3 scripts/validate-phase-one.py --analysis` na raiz. Esse modo usa uma cópia Git local sem checkout do HEAD do projeto, um PostgreSQL temporário e portas independentes. O instalador temporário do Playwright pode consultar o npm. Os dados são sintéticos. O teste cobre 1366 e 390 pixels. O comando sem a opção continua executando a regressão da Fase 1.

## IntelliJ Copy Stack • etapa 2.11.1

Cole a pilha diretamente em **Anexar stack trace**. Se o anexo já existe, abra **Ver análise** e use **Reprocessar** com o backend atualizado. O histórico mantém o resultado anterior.

```text
at java.util.Optional.orElseThrow(Optional.java:403)
at example.OrderService.findById(OrderService.java:52)
12 hidden frames
at example.OrderService$$SpringCGLIB$$0.findById(<generated>:-1)
```

O resultado esperado é uma pilha sem cabeçalho, com três chamadas disponíveis e doze ocultas. A análise parcial permite navegar pelos frames. Para identificar a exceção, anexe o stack trace completo com o cabeçalho original.

## Eclipse JDT • etapa 2.11.2

No Debug do Eclipse, copie uma pilha por vez e use **Anexar stack trace**. Escolha **Interpretar stack trace** ou **Reprocessar** para um anexo anterior. Exemplo sintético para uma investigação com a revisão Git do próprio Bug Detective e o pacote br.com.bugdetective configurado.

```text
Thread [main] (Suspended)
    PedidoDAO.salvar(Pedido) line: 185
    br.com.bugdetective.BugDetectiveApplication.main(String[]) line: 10
    Integer.parseInt(String, int) line: not available
```

A análise parcial preserva três chamadas. A primeira não informa o pacote. Na segunda, **Ver código** depende de a revisão conter a classe e a linha indicadas. A terceira não informa a linha Java. Use **Original** para conferir os parâmetros e a numeração física do anexo. A integração lê texto colado, sem conexão direta com o Eclipse.

## WildFly e JBoss • etapa 2.11.3

Anexe este exemplo sintético em uma investigação do próprio Bug Detective, com revisão Git e prefixo br.com.bugdetective configurados. Para um anexo existente, use **Reprocessar** após atualizar o backend.

```text
10:22:33,120 ERROR [org.jboss.as.ejb3.invocation] (default task-1) WFLYEJB0034: Falha: javax.ejb.EJBException: teste
    at deployment.demo-1.0.ear.app.war//br.com.bugdetective.BugDetectiveApplication.main(BugDetectiveApplication.java:10)
    at org.jboss.as.ejb3@26.1.3.Final//org.jboss.Exemplo.run(Exemplo.java:14)
10:22:33,122 ERROR [org.jboss.as.ejb3.invocation] (default task-2) java.lang.Error: outro
    at exemplo.Outra.run(Outra.java:2)
```

A primeira pilha contém dois frames. Expanda cada um para consultar o deployment e o módulo. O aviso da linha 4 leva ao próximo evento no original. Para investigar esse outro evento, crie um anexo separado. A compatibilidade cobre texto colado, sem conexão ao servidor, importação de arquivos de log ou suporte a formatos personalizados.

## Java EE e Jakarta EE • etapa 2.11.4

Exemplo sintético para o projeto Oldtown com o prefixo br.com.oldtown.pharma configurado. A mistura dos dois espaços de nomes serve para testar os filtros.

```text
javax.ejb.EJBException: Falha ao consultar pedido
    at deployment.oldtown.war//br.com.oldtown.pharma.order.service.impl.OrderServiceImpl.getOrder(OrderServiceImpl.java:84)
    at org.jboss.as.ejb3@26.1.3.Final//org.jboss.as.ejb3.tx.CMTTxInterceptor.processInvocation(CMTTxInterceptor.java:14)
    at javax.faces.webapp.FacesServlet.service(FacesServlet.java:38)
    at jakarta.persistence.EntityManager.flush(Unknown Source)
    at br.com.oldtown.pharma.Pedido$Proxy$_$$_WeldClientProxy.salvar(Unknown Source)
```

A lista começa com cinco frames. **Ocultar frameworks** mantém o serviço e o proxy Weld. Expanda o proxy para conferir o motivo da classificação. **Só aplicação** mantém apenas OrderServiceImpl.getOrder. A consulta ao código continua condicionada à resolução da revisão e da linha.

Para testar uma investigação ponta a ponta, consulte a [matriz de cenários Java legado](legacy-java-scenarios.md).

## Encerramento da Fase 2

Consulte o [relatório de validação](phase-two-validation.md) para reproduzir os testes. A versão do parser exibida no histórico é independente da versão da aplicação. Abrir um resultado anterior preserva os dados salvos. **Reprocessar** cria outro resultado para uma investigação aberta.
