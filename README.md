# OpenVPN Spider TV

Android TV용 VPNGate 무료 OpenVPN 서버 브라우저입니다.

## 현재 기능
- VPNGate 공개 서버 목록 조회
- 국가별 필터 및 서버 점수순 표시
- 선택한 서버의 .ovpn 프로필을 OpenVPN for Android로 전달
- 공인 IP 확인
- Android TV 리모컨 방향키로 서버 선택

## 실제 VPN 연결에 필요한 앱
이 프로젝트는 OpenVPN 프로토콜 엔진을 자체 내장하지 않습니다. 실제 암호화 터널은 별도 설치한 **OpenVPN for Android** 앱이 담당합니다. 이 앱에서 서버를 선택하고 **선택한 서버를 OpenVPN으로 열기**를 누르면 .ovpn 설정을 전달합니다. OpenVPN for Android에서 프로필을 가져와 저장하고 연결을 승인해야 합니다.

OpenVPN for Android 설치: https://github.com/schwabe/ics-openvpn/releases

따라서 OpenVPN for Android 없이 이 APK만으로 VPN 터널을 만들 수는 없습니다. 이 프로젝트는 해당 앱의 프로필 가져오기 기능을 사용하며 엔진 소스를 복사하거나 내장하지 않습니다.

## 빌드
GitHub Actions에서 arm64-v8a debug APK를 빌드합니다.

## 라이선스
이 저장소의 자체 소스는 GNU GPL version 2로 배포합니다. 전체 라이선스 문서는 LICENSE 파일을 참조하세요. OpenVPN for Android는 별도 프로젝트이며 GPLv2 및 자체 고지사항을 따릅니다. 원본 소스와 라이선스: https://github.com/schwabe/ics-openvpn
