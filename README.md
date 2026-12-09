# Compilador Jaca para MySQL

## Visao geral

O projeto analisa programas Jaca com JFlex e Java CUP, constrói uma AST e compila essa árvore para um script MySQL. Para executar um programa, use o MySQL online do [OneCompiler](https://onecompiler.com/mysql).

```mermaid
flowchart LR
    A["Arquivo .jaca"] --> B["Scanner JFlex"]
    B --> C["Parser Java CUP"]
    C --> D["Arvore AST"]
    D --> E["SQLCompiler<br/>Visitor&lt;String&gt;"]
    E --> F["Script MySQL"]
    F --> G["OneCompiler"]
```

O script cria as tabelas `jaca_input` e `jaca_output`, uma procedure `jaca_run`, chama a procedure e consulta os resultados. Ele usa sintaxe MySQL, incluindo `CREATE TABLE IF NOT EXISTS`, `DROP PROCEDURE IF EXISTS` e blocos `BEGIN ... END`. As diretivas `DELIMITER` mantêm o corpo da procedure como uma única instrução ao executar o script no editor.

## Requisitos

- JDK 17 ou superior.
- Maven 3.8 ou superior.
- Acesso ao [editor MySQL do OneCompiler](https://onecompiler.com/mysql) para executar o resultado.

O Maven gera o scanner e o parser a partir de `src/main/jflex/scanner.jflex` e `src/main/cup/parser.cup`. Não edite os arquivos gerados em `target/`. Não é necessária uma conexão JDBC local: o projeto gera o script, e o OneCompiler o executa.

## Compilar

Execute os comandos a partir desta pasta:

```bash
mvn clean test
mvn clean package
```

O JAR executável será criado em `target/jacacc-1.0-jar-with-dependencies.jar`.

## Gerar e executar SQL

Gere o script no terminal ou salve-o em arquivo:

```bash
java -jar target/jacacc-1.0-jar-with-dependencies.jar --compile examples/fatorial.jaca
java -jar target/jacacc-1.0-jar-with-dependencies.jar --compile examples/fatorial.jaca -o examples/fatorial.sql
```

Os exemplos adicionais `examples/entrada.jaca`, `examples/controle.jaca`, `examples/booleanos.jaca`, `examples/strings.jaca`, `examples/vetores.jaca` e `examples/rotinas.jaca` mostram leitura, fluxo condicional, tipos booleanos, textos, vetores e funções/procedimentos. Abra o [OneCompiler MySQL](https://onecompiler.com/mysql), cole o script gerado e execute-o. O script já chama `jaca_run()` e seleciona os valores gravados em `jaca_output`.

Para fontes que usam `read(x)`, insira uma linha por leitura no script gerado, logo depois de `DELETE FROM jaca_input;` e antes de `DROP PROCEDURE`:

```sql
INSERT INTO jaca_input (sequence_number, input_value) VALUES (1, 42);
```

Use valores de `sequence_number` começando em 1 e em ordem. Leituras dentro de laços também consomem a próxima linha; se faltarem valores, a procedure sinaliza erro. A tabela de saída é limpa a cada chamada.

## Linguagem Jaca implementada

| Construção | Exemplo |
| --- | --- |
| Atribuição | `total = 12;` |
| Impressão | `print(total + 1);` |
| Leitura numérica | `read(total);` |
| Bloco | `{ total = total + 1; print(total); }` |
| Comando vazio | `;` |
| Condicional sem `else` | `if (total > 0) then { print(total); }` |
| Condicional com `else` | `if (total == 0) then { print(0); } else { print(1); }` |
| Repetição | `while (total < 10) { total = total + 1; }` |
| Booleanos | `ativo = true; if (ativo) then { print(ativo); }` |
| Texto | `mensagem = "Ola, " + "Jaca"; print(mensagem);` |
| Vetor numerico | `valores = [10, 20]; print(valores[0]); valores[1] = 30;` |
| Funcao tipada | `function dobro(x: number): number { return x * 2; }` |
| Procedimento | `procedure mostrar(texto: string) { print(texto); } mostrar("Ola");` |

Operadores de expressão: menos unário; `*`, `/`, `%`; `+`, `-`; e os comparadores `==`, `!=`, `<`, `>`, `<=`, `>=`. Menos unário tem a precedência mais alta; os operadores binários associam à esquerda. Parênteses alteram a ordem. Comentários de fonte começam com `#` e vão até o fim da linha.

O tipo da variável é inferido pela primeira atribuição ou leitura. Números usam `DOUBLE PRECISION`, booleanos usam `BOOLEAN` e podem ser escritos como `true` e `false`, textos usam `LONGTEXT` e aspas duplas, e vetores usam `JSON`. `+` concatena duas strings ou soma dois números; igualdade de strings diferencia maiúsculas de minúsculas. Vetores são unidimensionais, aceitam apenas números, têm tamanho fixo definido pelo literal e usam índices iniciados em zero. O compilador valida índices constantes e o SQL verifica índices dinâmicos em tempo de execução. Aritmética exige números, condições de `if`/`while` exigem booleanos, comparações relacionais exigem números e igualdade exige operandos do mesmo tipo. O compilador rejeita variáveis usadas antes de atribuição e atribuições que misturam tipos. Leituras continuam numéricas; saídas numéricas, booleanas, textuais e vetores são registradas como texto em `jaca_output`. Literais string não aceitam quebras de linha nem aspas duplas internas.

Funções e procedimentos são declarados no nível principal e aceitam parâmetros escalares tipados (`number`, `boolean` ou `string`). Chamadas de função podem ser usadas em expressões; procedimentos são chamados como comandos. Ambos aceitam atribuições e fluxo `if`/`while`; procedimentos também podem usar `read` e `print`. Funções não fazem entrada/saída nem chamam procedimentos e devem retornar o tipo declarado em todos os caminhos. Vetores não podem ser parâmetros nem retornos de rotinas nesta etapa. Chamadas entre rotinas são ordenadas pelo compilador; recursão não é suportada.

## Arquitetura

| Arquivo ou pacote | Responsabilidade |
| --- | --- |
| `src/main/jflex/scanner.jflex` | Converte caracteres Jaca em tokens. |
| `src/main/cup/parser.cup` | Define a gramática e cria a AST. |
| `src/main/java/parser/Main.java` | CLI de compilação e parser. |
| `src/main/java/parser/ast/SQLCompiler.java` | Traduz a AST para MySQL. |
| `src/main/java/parser/ast/SemanticAnalyzer.java` | Infere tipos e valida expressões, inicialização e assinaturas de rotinas. |
| `src/main/java/parser/ast/RoutineParameter.java` | Representa parâmetros escalares tipados. |
| `src/main/java/parser/ast/statement/FunctionNode.java` | Representa uma função com retorno tipado. |
| `src/main/java/parser/ast/statement/ProcedureNode.java` | Representa um procedimento com efeitos de entrada/saída. |
| `src/main/java/parser/ast/statement/ReturnNode.java` | Representa o retorno de uma função. |
| `src/main/java/parser/ast/statement/ProcedureCallNode.java` | Representa uma chamada de procedimento. |
| `src/main/java/parser/ast/expression/FunctionCallNode.java` | Representa uma chamada de função em uma expressão. |
| `src/main/java/parser/ast/expression/BooleanNode.java` | Representa os literais `true` e `false`. |
| `src/main/java/parser/ast/expression/StringNode.java` | Representa literais textuais. |
| `src/main/java/parser/ast/expression/ArrayLiteralNode.java` | Representa vetores numéricos literais. |
| `src/main/java/parser/ast/expression/ArrayAccessNode.java` | Representa leitura de um elemento de vetor. |
| `src/main/java/parser/ast/statement/ArrayAssignNode.java` | Representa atualização de um elemento de vetor. |
| `src/test/java/parser/SQLCompilerTest.java` | Testa a geração do script MySQL. |
| `examples/` | Programas Jaca para compilar e executar no OneCompiler. |

O compilador coleta variáveis antes de gerar a procedure, para emitir todas as declarações locais no início do bloco. Identificadores Jaca são convertidos em nomes internos (`v0`, `v1` etc.) para evitar colisões com palavras reservadas do SQL.
