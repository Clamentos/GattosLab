fetchAndRenderSessionMetadata();

function fetchAndRenderSessionMetadata() {

    document.getElementById("submit-loader").className = "loader-visible";
    document.getElementById("session-count").innerText = `Sessions count: -`;

    const tableBody = document.getElementById("session-table-hook");
    tableBody.replaceChildren();

    fetch("/api/authentication/sessions", {method: "GET"}).then((response) => {

        if(response.status === 200) {

            response.text().then(text => {

                const lines = text.split('\n');
                let numLines = 0;

                for(const entry of lines) {

                    if(isOk(entry)) {

                        appendRow(entry, tableBody);
                        numLines++;
                    }
                }

                document.getElementById("session-count").innerText = `Sessions count: ${numLines}`;
            });
        }

        else {

            response.text().then(errorBody => pushError(errorBody));
        }
    })
    .catch(error_ => pushError(error_))
    .finally(() => document.getElementById("submit-loader").className = "loader");
}

function appendRow(entry, table) {

    const splits = entry.split('|');

    const tr = document.createElement("div");
    tr.className = "table-data-row";

    const sessionId = document.createElement("div");
    const fingerprint = document.createElement("div");
    const expiresAt = document.createElement("div");

    sessionId.className = "table-data-elem";
    sessionId.style.width = "45%";
    sessionId.innerText = splits[0];

    fingerprint.className = "table-data-elem";
    fingerprint.style.width = "40%";
    fingerprint.innerText = splits[1];

    expiresAt.className = "table-data-elem";
    expiresAt.style.width = "15%";
    expiresAt.style.textAlign = "center";
    expiresAt.innerText = formatDate(new Date(Number.parseInt(splits[2])));

    tr.appendChild(sessionId);
    tr.appendChild(fingerprint);
    tr.appendChild(expiresAt);

    table.appendChild(tr);
}
