# Maven Central에 Spring 라이브러리 배포하기

아래 명령은 게시가 끝난 1.9.0을 예로 듭니다. 새 배포에서는 새 버전 번호를 사용합니다. 1.9.0에서는 WebFlux 모듈을 포함해 라이브러리 11개와 BOM, 플러그인, 마커까지 총 14개 좌표를 검증합니다.

1.10.0 후보에는 테넌트 모듈을 포함해 총 15개 좌표가 있습니다.

이 절차는 사설 Nexus 배포와 별도로 실행합니다. 기존 공개 배포본(1.3.0, 1.4.0, 1.5.0, 1.9.0)의 POM에는 `Proprietary - internal use only`가 표시됩니다. 해당 배포본의 사용 조건과 체크섬은 변경하지 않습니다.

1.10.0 후보부터 [Apache License 2.0](../LICENSE)을 적용합니다. 서명 전에 `./spring/test-candidate.sh`로 BOM과 플러그인 마커를 포함한 모든 POM의 라이선스 이름과 URL, 각 바이너리·소스·Javadoc JAR의 `META-INF/LICENSE`와 `META-INF/NOTICE`를 검사합니다.

1. `python3 tools/version.py 1.9.0`으로 라이브러리와 소비 예제를 함께 올립니다. 이미 버전을 올렸다면 생략합니다. 업그레이드 안내와 API 후보를 준비하고 [검증 절차](development.md)에 따라 검사합니다.
2. 깨끗한 작업 디렉터리에서 JDK 17과 Gradle 래퍼로 아래 명령을 실행합니다. GnuPG 설정은 저장소 밖에 둡니다. 기본 설정 디렉터리는 `~/.config/iknow/central`이며 `--config`로 변경할 수 있습니다. 이 디렉터리에는 `gnupg` 키 저장소, `fingerprint` 파일과 소유자만 읽을 수 있는 `signing-pass` 파일이 필요합니다.

```sh
./spring/gradlew --no-daemon -p spring check publishAllPublicationsToCandidateRepository verifyApi
./spring/test-candidate.sh
./spring/verify-consumer.sh
python3 -B tools/central.py bundle 1.9.0
```

3. 번들 생성기는 BOM이 가리키는 모든 라이브러리와 플러그인, 플러그인 마커를 검사하고 각 파일의 서명을 검증합니다. 다른 깨끗한 작업 디렉터리에서 생성한 파일의 SHA-256을 `spring/SHA256SUMS-1.9.0`과 비교합니다. 서명 시각이 달라지는 ZIP 자체는 비교 대상에서 제외합니다.
4. [Central Portal](https://central.sonatype.com/publishing/deployments)에 `spring/build/iknow-back-1.9.0.zip`을 올립니다. 검증 후 BOM, 라이브러리, 플러그인, 플러그인 마커의 좌표와 버전을 확인하고 게시합니다. 이미 업로드한 버전은 배포 상태를 먼저 확인합니다.
5. 공개 저장소에 반영되면 `python3 -B tools/central.py verify 1.9.0`으로 전체 파일을 대조합니다. [버전 관리 지침](versioning.md)에 따라 소스 커밋과 API 기준선을 기록합니다.

공개 파일을 확인한 후 [공개 버전 기록](versioning.md#공개-버전-기록)에 따라 소스 커밋을 태그하고 GitHub Release를 작성합니다.
