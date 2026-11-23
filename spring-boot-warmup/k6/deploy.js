// Rolling Update, Blue-Green 전환 중 부하. 초당 RATE 건을 DURATION 동안 BASE_URL 의 /users/1 로 보낸다.
// 요청마다 새 연결을 맺어서, kube-proxy 가 연결 단위로 나누는 트래픽이 새 Pod 에도 바로 가게 한다.
import http from 'k6/http';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:30080';

export const options = {
	noConnectionReuse: true,
	scenarios: {
		constant: {
			executor: 'constant-arrival-rate',
			rate: Number(__ENV.RATE || 600),
			timeUnit: '1s',
			duration: __ENV.DURATION || '90s',
			preAllocatedVUs: 50,
			maxVUs: 300,
		},
	},
};

export default function () {
	http.get(`${BASE_URL}/users/1`, { timeout: '5s' });
}
