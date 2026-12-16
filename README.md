# Compilador de PostC

Compilador completo para a linguagem **PostC**, que combina expressões em RPN (Notação Polonesa Reversa) com a estrutura e sintaxe da linguagem C, compilando código-fonte `.postc` para **Assembly RISC-V 64-bit (RV64GC / ABI LP64D)** executável via QEMU.

## Etapas do Projeto

O compilador segue o pipeline clássico de compilação em Java com ANTLR4 e Maven:

- [x] **1. Análise Léxica e Sintática (`Parser`):** gramática em ANTLR4 (`PostC.g4`) para geração do *Lexer* e *Parser*.
- [x] **2. Construção da AST:** conversão da árvore de derivação em uma Árvore Sintática Abstrata (`AstBuilder` e nós em `postc.ast`).
- [x] **3. Análise Semântica e AST Tipada (`AST'`):** validação de escopos, tabela de símbolos (`SymbolTable`), simulação da pilha RPN, checagem de tipos, funções nativas e geração da `TypedAst` (`SemanticAnalyzer`).
- [x] **4. Geração de Código Intermediário (`IR` / `TAC`):** tradução da `TypedAst` para *Three-Address Code* (`TacGenerator` e `TacInstr`).
- [x] **5. Otimização de TAC:** *constant folding*, propagação de cópias e eliminação de código morto (`TacOptimizer`).
- [x] **6. Back-end RISC-V 64-bit e Runtime:** geração de Assembly RISC-V (`RiscVCodeGenerator`), biblioteca de *runtime* em C (`runtime/runtime.c`) e execução emulada com `qemu-riscv64`.

## Estrutura de Pastas

```text
postc-compiler/
├── Exemplos/                     # Programas de exemplo em PostC (.postc)
├── runtime/
│   └── runtime.c                 # Runtime em C (alocação de arrays, len, print, leitura)
├── src/
│   ├── antlr4/
│   │   └── PostC.g4              # Gramática léxica e sintática (ANTLR4)
│   └── java/postc/
│       ├── Main.java             # Ponto de entrada do compilador
│       ├── ast/                  # Nós da AST (Program, Stmt, Atom, Type) e AstBuilder
│       ├── semantic/             # SymbolTable, SemanticAnalyzer e TypedAst
│       ├── ir/                   # TacInstr, TacGenerator e TacOptimizer
│       └── codegen/              # RiscVCodeGenerator (geração de Assembly RV64GC)
├── postc.sh                      # Script de compilação, linkagem e execução em um comando
├── pom.xml                       # Configuração do Maven e plugin do ANTLR4
└── README.md
```

## Como Executar

### Pré-requisitos

* **Java (JDK 21+)** e **Apache Maven**
* **QEMU User Mode para RISC-V:** `qemu-riscv64`
* **Cross-compiler RISC-V com `glibc`:** `riscv64-linux-gnu-gcc` (nativo em distros Debian/Ubuntu, ou via **Podman** em distros como Fedora)

### Preparando o cross-compiler via Podman (uso único)

Se o `gcc-riscv64-linux-gnu` da sua distribuição não incluir a `glibc` (`stdio.h`), crie uma única vez a imagem local `localhost/postc-riscv`:

```bash
podman run --name riscv-builder docker.io/library/ubuntu:24.04 bash -c \
  "apt-get update -qq && apt-get install -y -qq gcc-riscv64-linux-gnu"
podman commit riscv-builder localhost/postc-riscv
podman rm riscv-builder
```

### Execução rápida (recomendado)

Dê permissão de execução ao script `postc.sh` (apenas na primeira vez):

```bash
chmod +x postc.sh
```

Para compilar um arquivo `.postc`, gerar o binário RISC-V e executá-lo no QEMU:

```bash
source postc.sh Exemplos/bubbleSort.postc
source postc.sh Exemplos/fibonacci.postc
source postc.sh Exemplos/media.postc
source postc.sh Exemplos/vetor.postc
```

### Execução manual (passo a passo)

1. **Gerar o Assembly (`output.s`) com o compilador Java:**
   ```bash
   mvn clean compile exec:java -Dexec.mainClass="postc.Main" -Dexec.args="Exemplos/media.postc"
   ```

2. **Montar e linkar com o `runtime.c`:**
   * Com `riscv64-linux-gnu-gcc` instalado localmente (com `glibc`):
     ```bash
     riscv64-linux-gnu-gcc -static output.s runtime/runtime.c -lm -o programa
     ```
   * Ou usando o container Podman:
     ```bash
     podman run --rm -v "$PWD:/work:Z" -w /work localhost/postc-riscv \
       riscv64-linux-gnu-gcc -static output.s runtime/runtime.c -lm -o programa
     ```

3. **Executar no QEMU:**
   ```bash
   qemu-riscv64 ./programa
   ```

## Guia de Extensão

Como o compilador é dividido em etapas independentes, adicionar qualquer recurso novo à linguagem segue sempre o mesmo fluxo pelo pipeline (alterando apenas as camadas necessárias):

1. **Sintaxe (`src/antlr4/PostC.g4`):** defina novos tokens ou regras gramaticais. Sempre que alterar este arquivo, rode `mvn compile` para o ANTLR4 regenerar o *Lexer* e o *Parser*.
2. **AST (`postc.ast`):** adicione ou atualize os nós da árvore (`Stmt`, `Atom`, `Type`) e o mapeamento no `AstBuilder`.
3. **Semântica (`postc.semantic`):** inclua as regras de validação de escopo, tipagem, funções nativas ou manipulação da pilha RPN no `SemanticAnalyzer`.
4. **Código Intermediário (`postc.ir`):** traduza o novo recurso para instruções TAC no `TacGenerator` (criando uma nova instrução em `TacInstr` apenas se as existentes não forem suficientes) e, se aplicável, adicione regras de otimização no `TacOptimizer`.
5. **Back-end e Runtime (`postc.codegen` e `runtime/runtime.c`):** implemente a tradução para Assembly RISC-V no `RiscVCodeGenerator`. Para operações que dependam de I/O, alocação de memória ou biblioteca padrão C, crie uma função auxiliar em `runtime/runtime.c` e chame-a a partir do código gerado.