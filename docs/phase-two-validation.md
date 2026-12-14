# Fase 2 • validação da versão 0.2.0

14 de dezembro de 2026. Base 2fe948d, PR #28, mais as alterações de fechamento em test/phase-two-validation. A versão está preparada para revisão. A publicação depende do merge, da conferência do commit e da tag. O parser permanece em 1.4.0.

## Resultado

| Verificação | Evidência local |
| --- | --- |
| Backend | Gradle com JDK 21 e Spring Boot 3.5.12. 298 testes, zero falhas, erros ou ignorados. O manifesto do JAR informa Implementation-Version 0.2.0. |
| Frontend | Node 22.24.0 e npm 11.21.3. 35 testes em seis arquivos. TypeScript e Vite concluídos. Os dois registros de versão do lockfile coincidem com package.json. |
| Fase 1 | Chrome em 1366 e 390 px com PostgreSQL 17 descartável. Projeto, revisão manual, investigação, estados, anexo mascarado, dashboard e CSRF. |
| Fase 2 | Chrome com API real, repositório temporário e PostgreSQL isolado. Configuração e restauração de pacotes, filtros, histórico, reabertura, navegação ao original, Monaco, busca e modo de consulta. |
| Persistência | Flyway V1–V6 em base nova e passagem de V4 a V5 e V6 em esquema isolado. O teste preserva anexo mascarado e prefixos do resumo V5, verifica herança no projeto e reaplica a V6 sem nova migração. |
| Limites e isolamento | Testes de 256 KiB e excesso, profundidade, avisos, duplicidade concorrente e rollback, escopo de anexos, caminhos externos, links, codificação e tamanho do arquivo, revisão divergente e módulos ambíguos. |

O teste de navegador verifica ausência de chamadas externas pela página. Dois marcadores sintéticos, uma mensagem e uma linha de fonte, não apareceram no log da API durante o fluxo. A verificação é pontual. O mascaramento é parcial e não substitui a remoção prévia de dados confidenciais. Não há autenticação de usuários. Restrinja a execução ao loopback.

## Compatibilidade

As [quatro amostras](../backend/src/test/resources/jvm/) vieram da execução de [TraceSample](../scripts/TraceSample.java) em OpenJDK 8u514, 11.0.16, 17.0.21.1 e 21.0.13.1. Todas preservaram cinco frames explícitos, uma exceção suprimida e a causa NullPointerException. O módulo java.base aparece a partir da amostra 11. O backend executou em Java 21.

Para regenerar uma amostra, compile com `javac --release 8 -d "$TMPDIR_AMOSTRA" scripts/TraceSample.java` em um diretório temporário existente e execute `"$JAVA_HOME/bin/java" -cp "$TMPDIR_AMOSTRA" TraceSample` com cada JVM. A linha de Objects.java depende da distribuição. A [matriz de IDEs e servidores](legacy-java-scenarios.md) usa dados sintéticos. Não houve conexão a servidores corporativos.

## Medição do parser

Entrada ASCII de 262.144 bytes, 4.368 frames, dez aquecimentos e 30 medições sequenciais em uma JVM 21 com heap máximo de 128 MiB. O tempo p50 foi 11,46 ms e o p95 foi 21,78 ms. A alocação p50 na thread foi 9,95 MiB por análise. Percentis por posto mais próximo. O contador mede bytes alocados, sem indicar memória retida ou pico de uso. A medição exclui captura, HTTP, classificação, banco e Git. É uma referência local sem compromisso de latência.

## Reprodução

Na raiz do repositório, use os pré-requisitos do [README](../README.md). Os comandos abaixo pressupõem cache Gradle e dependências do frontend instaladas. O navegador exige Docker, Chrome e npm. A suíte usa bancos e portas próprios.

```bash
export PATH="$PWD/.tools/node_modules/.bin:$PATH"
(cd backend && ./gradlew build --offline --console=plain)
(cd frontend && npm test && npm run build)
python3 scripts/validate-phase-one.py
python3 scripts/validate-phase-one.py --analysis
java -Xmx128m -cp backend/build/classes/java/main scripts/MeasureParser.java
git diff --check
```

## Limitações e publicação

- O Vite avisou sobre o pacote principal de 500,83 kB e o editor de 2.901,03 kB minificados. O editor carrega sob demanda.
- Só referências verificadas permitem abrir código. A causa mais profunda registrada não confirma o motivo do defeito. A Fase 3 prevê indexação e grafo de chamadas.
- Antes da publicação, revisar o PR, confirmar o merge na master, conferir o commit e a ausência de uma tag conflitante. Criar a tag anotada v0.2.0 no commit aprovado e publicar a release pelo responsável.
