Chart.defaults.color = "#ffffff";
Chart.defaults.datasets.line.fill = false;
Chart.defaults.elements.line.borderWidth = 1;
Chart.defaults.elements.point.pointRadius = 0;

const today = new Date();
const defaultTimeResolution = 600000;
let activeCharts = [];

today.setUTCHours(0, 0, 0, 0);

const todayTime = today.getTime();
const nextDayTime = todayTime + 86400000;

document.getElementById("start-timestamp").value = today.toISOString().slice(0, 16);
document.getElementById("end-timestamp").value = new Date(nextDayTime).toISOString().slice(0, 16);
document.getElementById("submit-loader").className = "loader-visible";

fetchAndRenderSystemMetrics(todayTime, nextDayTime, defaultTimeResolution);

function onSubmitEvent(event) {

    event.preventDefault();
    document.getElementById("submit-loader").className = "loader-visible";

    for(const oldChart of activeCharts) {

        oldChart.destroy();
    }

    activeCharts = [];

    const formStartTimestamp = event.target.startTimestamp.value;
    const formEndTimestamp = event.target.endTimestamp.value;
    const resolution = event.target.resolution.value;

    const range = normalizeTimeRange(formStartTimestamp, formEndTimestamp, today);
    fetchAndRenderSystemMetrics(range.start, range.end, isOk(resolution) ? Number(resolution) * 1000 : defaultTimeResolution);
}

function fetchAndRenderSystemMetrics(startTimestamp, endTimestamp, resolution) {

    fetch("/api/observability/system-metrics", {

        method: "GET",
        headers: { "Filter": `${startTimestamp}|${endTimestamp}|${resolution}` }

    }).then(response => {

        if(response.status === 200) {

            response.json().then(json => {

                renderLineChart(activeCharts, "chart0", "Threads", json.threads);
                renderLineChart(activeCharts, "chart1", "Classes loaded", json.classes);
                renderLineChart(activeCharts, "chart2", "Connected IPs", json.connectedIps);
                renderLineChart(activeCharts, "chart3", "IO utilization", json.ioUtilization);
                renderLineChart(activeCharts, "chart4", "Garbage collector", json.garbageCollector);
                renderLineChart(activeCharts, "chart5", "CPU utilization (%)", json.cpuUtilization);
                renderLineChart(activeCharts, "chart6", "Memory utilization (Bytes)", json.memoryUtilization);
                renderLineChart(activeCharts, "chart7", "Request metrics equilibrium", json.requestMetricsEquilibrium);
                renderLineChart(activeCharts, "chart8", "Storage utilization (Bytes)", json.storageUtilization);
                renderLineChart(activeCharts, "chart9", "Sockets", json.sockets);
            });
        }

        else {

            response.text().then(errorBody => pushError(errorBody));
        }
    })
    .catch(error_ => pushError(error_))
    .finally(() => document.getElementById("submit-loader").className = "loader");
}
