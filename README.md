# Compilador de PostC

Projeto de compilador para uma linguagem criada chamada **PostC**, que combina elementos de PostScript — utilizando RPN (Notação Polonesa Reversa) para expressões — com a estrutura e sintaxe da linguagem C.

## Etapas do Projeto

O compilador segue o pipeline clássico de compilação em Java com ANTLR4 e Maven:

- [x] **1. Análise Léxica e Sintática (`Parser`):** definição da gramática em ANTLR4 (`PostC.g4`) para geração do *Lexer* e *Parser*.
- [x] **2. Construção da AST:** transformação da árvore de derivação em uma Árvore Sintática Abstrata (`AstBuilder` e nós em `postc.ast`).
- [x] **3. Análise Semântica e AST Tipada (`AST'`):** validação de escopos, tabela de símbolos (`SymbolTable`), simulação da pilha RPN, checagem de tipos, funções nativas e geração da `TypedAst` (`SemanticAnalyzer`).
- [x] **4. Geração de Código Intermediário (`IR` / `TAC`):** tradução da `TypedAst` para *Three-Address Code* (`TacGenerator` e `TacInstr`).
- [ ] **5. Otimização de TAC *(opcional)*:** *constant folding*, propagação de cópias e eliminação de código morto.
- [ ] **6. Back-end Final (`Code Generation` ou `Interpreter`):** geração de código-alvo a partir do TAC ou interpretação direta.

## Estrutura de Pastas

```text
postc-compiler/
├── Exemplos/                     # Programas de exemplo escritos em PostC (.postc)
├── src/
│   ├── antlr4/                   # Gramática ANTLR4 (PostC.g4)
│   └── java/postc/
│       ├── Main.java             # Ponto de entrada do compilador
│       ├── ast/                  # Nós da AST (Program, Stmt, Atom, Type) e AstBuilder
│       ├── semantic/             # SymbolTable, SemanticAnalyzer e TypedAst
│       └── ir/                   # Representação Intermediária (TacInstr e TacGenerator)
├── pom.xml                       # Configuração do Maven e plugin do ANTLR4
└── README.md
```

## Como Executar

### Pré-requisitos

* **Java (JDK 21+)**
* **Apache Maven**

### Compilar o projeto

O comando abaixo gera automaticamente os arquivos do ANTLR4 a partir da gramática e compila o código Java:

```bash
mvn clean compile
```

### Executar o compilador

Você pode executar a classe `postc.Main` diretamente pela sua IDE ou via terminal com Maven:

```bash
mvn exec:java -Dexec.mainClass="postc.Main" -Dexec.args="Exemplos/media.postc"
```

*(Caso o caminho do arquivo `.postc` esteja definido diretamente no `Main.java`, basta rodar sem o parâmetro `-Dexec.args`.)*

## Exemplo de Entrada e Saída Esperada

Atualmente, o compilador valida o código-fonte (análise léxica, sintática e semântica) e imprime no terminal o **Código de Três Endereços (TAC)** correspondente.

### Entrada (`.postc`)

```c
int[] toVector(int a, int b) {
    int[] vetor = [a, b];
    return vetor;
}

int main() {
    int a = 3;
    int b = 5;
    int[] vetor = toVector(a, b);
    print(vetor);
    return 0;
}
```

### Saída no terminal (TAC)

```text
Análise semântica OK! Gerando TAC...

func toVector(a, b):
    t0 = new_array 2
    t0[0] = a
    t0[1] = b
    vetor = t0
    return vetor

func main():
    a = 3
    b = 5
    param a
    param b
    t0 = call toVector, 2
    vetor = t0
    param vetor
    call print, 1
    return 0
```

Caso haja erros de sintaxe ou de semântica (como variável não declarada, tipos incompatíveis ou *stack underflow* em uma expressão RPN), o compilador interrompe a geração do TAC e lista os erros encontrados no terminal.