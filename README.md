# FIAP X | Vídeo para PNG

Implementação em Java 21 e Spring Boot. Os arquivos Go e o Dockerfile original permanecem na raiz para comparação. A versão Java usa Dockerfile.java21.

## Executar

Na raiz do repositório, entre na pasta com `cd fiapx-java`. Execute os comandos abaixo nessa pasta.

Com Docker Desktop ativo, execute `docker compose up --build` dentro de `fiapx-java`. Abra http://localhost:8080, crie uma conta, selecione um ou mais vídeos e clique em **Enviar vídeos**. A lista é atualizada a cada três segundos. Use **Baixar ZIP** após a conclusão. Para parar preservando os volumes, execute `docker compose down`.

Para executar no Windows sem Docker, use `.\iniciar.ps1` no PowerShell. O script usa Java 21, gera o JAR com Maven se estiver ausente e procura FFmpeg na variável FFMPEG, na pasta de ferramentas de teste ou no PATH. Após alterar o código, rode `mvn verify` antes de iniciar. Em outros sistemas com FFmpeg no PATH, execute `mvn verify` e `java -jar target/fiapx-1.0.0-exec.jar --server.address=127.0.0.1`. O modo local reúne API e processamento numa JVM com H2 em data/. As contas locais são independentes das contas do Compose.

## Arquitetura

```mermaid
flowchart LR
  UI[Navegador] -->|HTTP e sessão| API[API Java]
  API -->|contas e fila| DB[(PostgreSQL)]
  API -->|grava vídeo e lê ZIP| FS[(Volume videos)]
  W[Workers Java] -->|reserva e atualiza| DB
  W -->|lê vídeo e grava ZIP| FS
  W --> F[FFmpeg]
```

A mesma imagem roda em dois papéis. A API autentica com sessão, BCrypt e CSRF. Cada worker executa duas tarefas concorrentes. Para ampliar no mesmo host, use `docker compose up -d --scale worker=3`. A fila usa a tabela videos no próprio PostgreSQL. Assim o registro do vídeo já é a mensagem persistente. O script [schema.sql](src/main/resources/schema.sql) roda na criação do volume do banco.

1. A API grava o arquivo com UUID e insere QUEUED antes de responder 202. Uma falha antes da confirmação pode deixar um arquivo órfão. Não há garantia de entrega antes do 202.
2. Os workers consultam a fila e disputam cada item via UPDATE condicional. Apenas quem altera a linha inicia a tentativa. PROCESSING expira em 20 minutos se o processo cair. Cada tentativa usa um ZIP próprio e só a tentativa atual publica o resultado.
3. O FFmpeg tem limite de dez minutos e extrai um PNG por segundo. O ZIP contém frame_0001.png e seguintes. DONE libera o download ao dono e remove a entrada. FAILED preserva a entrada e exibe um aviso persistente na biblioteca. O usuário pode reenviar o vídeo.

## Contrato HTTP

Use cookies de sessão. Antes de cada POST consulte GET /csrf e envie token no cabeçalho X-CSRF-TOKEN. POST /register e /login recebem username e password como formulário. POST /logout encerra a sessão.

| Rota | Comportamento |
|---|---|
| GET / | Interface web |
| POST /upload | Multipart video, até 500 MB por envio. MP4, AVI, MOV, MKV, WMV, FLV e WebM. Retorna 202 com id e status |
| GET /api/status | username, total e files da conta, incluindo estado, nome, data, contagem e link quando pronto |
| GET /download/{filename} | ZIP do dono ou 404 para resultado indisponível ou alheio |

O Go aguardava a conversão no upload. Agora consulte o id na listagem para obter zip_path, frame_count e download_url. A lista de nomes das imagens fica no índice do próprio ZIP. Os ZIPs antigos sem dono não são importados.

## Verificação e entrega

- `mvn verify` testa a retomada de uma reserva expirada sem afetar outra ativa.
- `python smoke.py` usa Python 3, FFmpeg e o JAR compilado. Inicia a API temporária na porta 18088 com H2 em memória, envia 12 vídeos e um arquivo inválido e verifica os IDs, os ZIPs e o isolamento entre usuários. Consulte [o roteiro de entrega](ENTREGA.md) para o teste de reinício com PostgreSQL.
- GitHub Actions executa a compilação, testes e recuperação da fila no Compose. Push na main publica a imagem no GHCR com a tag do commit se o repositório permitir escrita em Packages. Implantação em servidor depende do ambiente de destino.
- Para demonstrar, apresente o diagrama, envie dois vídeos e um MP4 inválido, abra o ZIP, troque de conta e mostre a persistência após reiniciar o Compose.

## Limites operacionais

Configuração de demonstração local. Defina DB_PASSWORD antes de inicializar o banco fora do ambiente de teste. Para produção, configure TLS, limites de disco, retenção de falhas e arquivos órfãos, isolamento do FFmpeg e monitoramento. O limite de upload não limita o tamanho dos PNGs. O volume compartilhado atende um host. Vários hosts exigem armazenamento compartilhado e réplicas da API precisam compartilhar sessões ou usar afinidade.



