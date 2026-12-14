# 3.2 • Descoberta estática de projetos Java

[ProjectDiscovery](../backend/src/main/java/br/com/bugdetective/sourceindex/domain/discovery/ProjectDiscovery.java) recebe uma lista de caminhos relativos de uma única revisão, uma função que devolve o texto de descritores e configurações por módulo. A [etapa 3.3](revision-sources.md) fornece as entradas após validar autorização, commit, tipo de arquivo, tamanho e codificação. A função só recebe caminhos de descritores presentes na lista. Nenhuma referência lida do XML ou Gradle aciona outra leitura.

| Entrada | Dados reconhecidos |
| --- | --- |
| pom.xml | artifactId, modules, propriedades de compilação, maven-compiler-plugin, diretórios Java e dependências diretas |
| settings.gradle e settings.gradle.kts | rootProject.name e include com nomes literais, inclusive :grupo:modulo |
| build.gradle e build.gradle.kts | sourceCompatibility, targetCompatibility, languageVersion, options.release, sourceSets.main/test.java.srcDir(s) e dependências literais |
| build.xml | Nome, javac com srcdir simples, source, target, release e pathelement com location |
| .project e .classpath | Nome, referências a projetos, entradas src, atributo test, lib e JRE_CONTAINER com JavaSE |

## Como interpretar o resultado

O diretório do descritor identifica o módulo. O ponto representa a raiz. Descritores no mesmo diretório se complementam. Cada arquivo pertence ao módulo mais próximo. O resultado ordena módulos e arquivos por caminho. Consulte production() para indexar apenas produção. sources() inclui também testes.

Sem configuração explícita, a descoberta reconhece src/main/java, src e arquivos Java diretamente na raiz do módulo. Separa src/test/java, src/test, src/tests, src/integrationTest, test e tests. Exclui diretórios ocultos, build, target, out, generated, node_modules e recursos convencionais.

Por exemplo, para um módulo legado com fontes em codigo e testes em qa, forneça a configuração abaixo no terceiro argumento de discover.

```java
Map.of("legado", new Settings(8, Map.of("codigo", Scope.MAIN, "qa", Scope.TEST)))
```

Um nível manual substitui as declarações. Um mapa de raízes nulo mantém a descoberta automática. Um mapa vazio exclui todas as raízes do módulo. Os campos origin e levelOrigins indicam o descritor, a convenção ou a configuração manual. Níveis ausentes, incompatíveis ou fora de 8, 11, 17 e 21 deixam javaLevel sem valor e produzem avisos.

## Limites

A descoberta aceita até 100 mil entradas e ignora com aviso descritores ausentes ou acima de 524.288 unidades UTF-16. O leitor XML rejeita DTD e restringe a profundidade a 96 níveis. O leitor Gradle reconhece um subconjunto de declarações por linha. DYNAMIC_CONFIGURATION sinaliza conteúdo dinâmico ou sintaxe não interpretada. Uma declaração encontrada é uma evidência textual e pode divergir do build efetivo.

O componente não executa scripts nem resolve pais Maven, perfis, variáveis Ant, catálogos Gradle ou dependências transitivas. Em layouts personalizados, confira as raízes e os avisos antes de usar o resultado. A configuração manual existe no domínio e ainda não tem tela.

Os [testes](../backend/src/test/java/br/com/bugdetective/sourceindex/ProjectDiscoveryTest.java) usam descritores em memória. Execute em backend com JDK 21 e cache Gradle disponível.

```bash
./gradlew test --offline --tests '*ProjectDiscoveryTest'
```
