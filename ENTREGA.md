# Roteiro de conclusão • FIAP X

O PDF separa funcionalidades essenciais, requisitos técnicos e entregáveis das páginas 3 e 4. As tecnologias da seção de recomendações são opções. A solução usa PostgreSQL como fila durável, API e workers em processos separados, volumes persistentes e aviso de erro na biblioteca do usuário.

## 1. Preparar o repositório

O [repositório do projeto](https://github.com/Mateusborg98/fiapx) usa a pasta Java como raiz. Confira se os avaliadores terão acesso. Antes de cada push, revise os arquivos versionados e exclua credenciais, vídeos, dados locais, arquivos compilados e o PDF da disciplina.

## 2. Validar o fluxo do usuário

Execute os comandos do README da raiz. Abra duas sessões independentes, por exemplo uma janela comum e outra privada.

| Ação | Critério de aceite |
|---|---|
| Consultar /api/status sem sessão | HTTP 401 |
| Criar conta e entrar com senha | Biblioteca individual visível |
| Enviar vários vídeos | Cada envio aceito ganha um ID e aparece no histórico |
| Baixar um vídeo de três segundos já processado | ZIP abre com três PNGs numerados |
| Enviar texto com extensão .mp4 | A interface exibe aviso de falha e orientação para reenviar |
| Usar a segunda conta | Histórico separado e HTTP 404 ao tentar baixar o ZIP da primeira conta |

## 3. Testar fila, recuperação e escala

**Resultado local em 28/12/2026.** Com dois workers em Docker Compose e PostgreSQL 16, os 13 IDs aceitos com workers parados permaneceram na fila depois de reiniciar o banco e a API. Ao retomar, foram verificados 12 ZIPs de três PNGs e uma falha esperada. A consulta anônima retornou 401 e o download por outra conta retornou 404. O teste usou vídeos sintéticos pequenos e não mede a capacidade máxima do servidor.

Para reproduzir automaticamente em uma instância exclusiva de testes, suba o Compose conforme o README, configure `$env:FIAPX_URL='http://127.0.0.1:8080'` e execute `python smoke.py --restart-test` na mesma pasta e com o mesmo projeto Compose. Esse comando interrompe os workers e reinicia o banco e a API. As sessões abertas expiram. A pipeline usa esse modo.

Na raiz do repositório execute `mvn verify` e depois `python smoke.py` com Java 21, Maven, Python 3 e FFmpeg no PATH. O teste local usa H2 temporário. Para testar a instância Compose, configure `$env:FIAPX_URL='http://127.0.0.1:8080'` no PowerShell e repita `python smoke.py`. O teste cria duas contas aleatórias e mantém seus dados no ambiente externo. Use apenas uma instância de teste.

1. Execute `docker compose stop worker`. Envie vídeos e confirme que aparecem na fila. Anote os IDs retornados em /api/status.
2. Execute `docker compose down` e depois `docker compose up -d --scale worker=2 --wait`. Preserve os volumes. Entre novamente e confira se os mesmos IDs chegaram ao estado final.
3. Confira as réplicas com `docker compose ps`. Para observar paralelismo, envie vídeos longos e procure dois itens em processamento simultâneo.
4. Compare os IDs aceitos com os resultados. O teste automatizado dispara 12 vídeos válidos com até seis requisições simultâneas e um arquivo inválido. Exige 13 IDs distintos, 12 ZIPs íntegros e uma falha identificada. Isso cobre um pico controlado. Dimensione disco, CPU e limites conforme a carga real.

## 4. Publicar e validar CI/CD

Após o primeiro push na main, confira no GitHub Actions a execução do Maven, os testes HTTP com H2 e PostgreSQL e a publicação no GitHub Container Registry. Registre os links do repositório, da execução verde e da imagem com a tag do commit. Confirme a permissão de escrita em Packages. A entrega contínua publica a imagem. Se a banca exigir implantação em servidor, será necessário configurar o destino e suas credenciais.

## 5. Gravar e entregar

| Tempo | Demonstração |
|---|---|
| 0–1 min | Objetivo e evolução do protótipo Go |
| 1–3 min | Diagrama, fila, persistência e SQL |
| 3–6 min | Login, upload, processamento paralelo e conteúdo do ZIP |
| 6–8 min | Falha, segunda conta e recuperação da fila |
| 8–9 min | Testes, GitHub Actions e imagem publicada |

Antes de entregar, abra os links com uma conta que tenha as mesmas permissões dos avaliadores. Inclua documentação, script SQL, URL do GitHub e vídeo com até dez minutos.

