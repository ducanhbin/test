#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#include <shellapi.h>
#include <mmsystem.h>
#include "core.hpp"
#include <algorithm>
#include <array>
#include <chrono>
#include <cmath>
#include <cstring>
#include <string>
using namespace svbk;
namespace {
constexpr UINT TRAY=WM_APP+10,SHOW=WM_APP+11,QUIT=WM_APP+12;
constexpr UINT HIDE_KEY=101,QUIT_KEY=102;
constexpr uint32_t MAGIC=0x4b425653;
HWND window{};Assets assets;Renderer renderer;State state;
HBITMAP bmp{};HDC memory{};void* bits{};bool visible=true,demo=false,seen=false,audioPlaying=false,layerWarned=false;
bool worldJoinSeen=false,fallbackLogged=false;std::wstring worldLogPath;std::string logPending;uint64_t worldLogOffset=0;
uint64_t lastSeq=0,lastPid=0;auto activated=std::chrono::steady_clock::now();auto lastRead=activated,lastState=activated,lastPosition=activated;
auto lastLogRead=activated;
auto lastHeartbeat=activated;
std::wstring sibling(const wchar_t* file){std::array<wchar_t,32768> path{};DWORD n=GetModuleFileNameW(nullptr,path.data(),DWORD(path.size()));
 if(!n||n==path.size())return file;std::wstring p(path.data(),n);auto i=p.find_last_of(L"\\/");return p.substr(0,i+1)+file;}
std::string narrow(const std::wstring& s){int size=WideCharToMultiByte(CP_UTF8,0,s.c_str(),-1,nullptr,0,nullptr,nullptr);if(size<=1)return {};
 std::string out(size,'\0');WideCharToMultiByte(CP_UTF8,0,s.c_str(),-1,out.data(),size,nullptr,nullptr);out.resize(size-1);return out;}
std::wstring statePath();
void diagnostic(const wchar_t* message){std::wstring path=statePath();auto slash=path.find_last_of(L"\\/");if(slash==std::wstring::npos)return;
 std::wstring dir=path.substr(0,slash);CreateDirectoryW(dir.c_str(),nullptr);
 std::wstring log=dir+L"\\overlay.log";HANDLE h=CreateFileW(log.c_str(),FILE_APPEND_DATA,FILE_SHARE_READ|FILE_SHARE_WRITE,nullptr,OPEN_ALWAYS,FILE_ATTRIBUTE_NORMAL,nullptr);
 if(h==INVALID_HANDLE_VALUE)return;
 std::string utf8=narrow(std::wstring(message)+L"\r\n");DWORD n=0;WriteFile(h,utf8.data(),DWORD(utf8.size()),&n,nullptr);CloseHandle(h);
}
std::wstring statePath(){std::array<wchar_t,32768> data{};DWORD n=GetEnvironmentVariableW(L"LOCALAPPDATA",data.data(),DWORD(data.size()));
 if(n&&n<data.size())return std::wstring(data.data(),n)+L"\\SVBK-Overlay\\state.bin";
 n=GetEnvironmentVariableW(L"USERPROFILE",data.data(),DWORD(data.size()));
 return n&&n<data.size()?std::wstring(data.data(),n)+L"\\.local\\share\\SVBK-Overlay\\state.bin":L"state.bin";}
void writeHeartbeat(){auto path=statePath();auto slash=path.find_last_of(L"\\/");if(slash==std::wstring::npos)return;
 path=path.substr(0,slash+1)+L"heartbeat.bin";
 HANDLE h=CreateFileW(path.c_str(),GENERIC_WRITE,FILE_SHARE_READ|FILE_SHARE_WRITE|FILE_SHARE_DELETE,nullptr,CREATE_ALWAYS,FILE_ATTRIBUTE_NORMAL,nullptr);
 if(h==INVALID_HANDLE_VALUE)return;DWORD pid=GetCurrentProcessId(),written=0;WriteFile(h,&pid,sizeof(pid),&written,nullptr);CloseHandle(h);
}
void readState(){auto path=statePath();HANDLE h=CreateFileW(path.c_str(),GENERIC_READ,FILE_SHARE_READ|FILE_SHARE_WRITE|FILE_SHARE_DELETE,nullptr,OPEN_EXISTING,FILE_ATTRIBUTE_NORMAL,nullptr);
 if(h==INVALID_HANDLE_VALUE)return;uint8_t b[80]{};DWORD got=0;BOOL ok=ReadFile(h,b,sizeof b,&got,nullptr);CloseHandle(h);
 State next{};uint64_t sequence=0,pid=0;
 if(!ok||!decodeState(b,got,next,sequence,pid))return;
 if(seen&&lastSeq==sequence&&lastPid==pid)return;
 lastSeq=sequence;lastPid=pid;seen=true;bool was=state.active;state=next;
 if(!was&&state.active)activated=std::chrono::steady_clock::now();lastState=std::chrono::steady_clock::now();
}
void readWorldLog(){
 if(worldLogPath.empty()){
  auto cfg=sibling(L"world-log.txt");HANDLE h=CreateFileW(cfg.c_str(),GENERIC_READ,FILE_SHARE_READ|FILE_SHARE_WRITE|FILE_SHARE_DELETE,nullptr,OPEN_EXISTING,FILE_ATTRIBUTE_NORMAL,nullptr);
  if(h==INVALID_HANDLE_VALUE)return;char raw[32768]{};DWORD got=0;BOOL ok=ReadFile(h,raw,sizeof(raw)-1,&got,nullptr);CloseHandle(h);
  if(!ok||!got||got>=sizeof(raw))return;while(got&&(raw[got-1]=='\n'||raw[got-1]=='\r'))--got;
  int count=MultiByteToWideChar(CP_UTF8,MB_ERR_INVALID_CHARS,raw,int(got),nullptr,0);
  if(count<=0)return;worldLogPath.resize(size_t(count));
  if(!MultiByteToWideChar(CP_UTF8,MB_ERR_INVALID_CHARS,raw,int(got),worldLogPath.data(),count)){worldLogPath.clear();return;}
 }
 HANDLE h=CreateFileW(worldLogPath.c_str(),GENERIC_READ,FILE_SHARE_READ|FILE_SHARE_WRITE|FILE_SHARE_DELETE,nullptr,OPEN_EXISTING,FILE_ATTRIBUTE_NORMAL,nullptr);
 if(h!=INVALID_HANDLE_VALUE){
  LARGE_INTEGER size{};if(GetFileSizeEx(h,&size)&&size.QuadPart>=0){
   uint64_t length=uint64_t(size.QuadPart);
   if(length<worldLogOffset){worldLogOffset=0;logPending.clear();}
   if(length-worldLogOffset>65536){worldLogOffset=length-65536;logPending.clear();}
   LARGE_INTEGER at{};at.QuadPart=LONGLONG(worldLogOffset);
   if(length>worldLogOffset&&SetFilePointerEx(h,at,nullptr,FILE_BEGIN)){
    char raw[65536];DWORD got=0;
    if(ReadFile(h,raw,DWORD(std::min<uint64_t>(length-worldLogOffset,sizeof(raw))),&got,nullptr)){
     worldLogOffset+=got;logPending.append(raw,got);
     size_t end=0;
     while((end=logPending.find('\n'))!=std::string::npos){
      if(joinedWorldLine(std::string_view(logPending.data(),end)))worldJoinSeen=true;
      logPending.erase(0,end+1);
     }
     if(logPending.size()>4096)logPending.clear();
    }
   }
  }
  CloseHandle(h);
 }
 if(worldJoinSeen&&!state.active&&std::chrono::steady_clock::now()-lastState>std::chrono::milliseconds(800)){
  state.active=true;activated=std::chrono::steady_clock::now();
  if(!fallbackLogged){diagnostic(L"world joined; activated independent companion fallback");fallbackLogged=true;}
 }
}
void updateAudio(){
 bool stale=std::chrono::steady_clock::now()-lastState>std::chrono::milliseconds(600);
 bool shouldPlay=state.active&&(demo||state.carried||stale||!state.anchored);
 if(shouldPlay==audioPlaying)return;
 if(shouldPlay){auto path=sibling(L"attack_dance.wav");
   audioPlaying=PlaySoundW(path.c_str(),nullptr,SND_FILENAME|SND_ASYNC|SND_LOOP|SND_NODEFAULT)!=FALSE;
   if(!audioPlaying)diagnostic(L"audio file could not be played");
 }else{PlaySoundW(nullptr,nullptr,0);audioPlaying=false;}
}
struct GameArea{DWORD pid;RECT rect{};long best=0;};
BOOL CALLBACK findGame(HWND h,LPARAM arg){
 auto& found=*reinterpret_cast<GameArea*>(arg);DWORD pid=0;GetWindowThreadProcessId(h,&pid);
 if(pid!=found.pid||!IsWindowVisible(h)||IsIconic(h)||GetWindow(h,GW_OWNER))return TRUE;
 RECT r{};if(!GetClientRect(h,&r))return TRUE;long w=r.right-r.left,hg=r.bottom-r.top;
 if(w<W||hg<H||w*hg<=found.best)return TRUE;
 POINT origin{0,0};if(!ClientToScreen(h,&origin))return TRUE;
 found.rect={origin.x,origin.y,origin.x+w,origin.y+hg};found.best=w*hg;return TRUE;
}
void positionOverlay(){
 if(!window)return;
 int desktopX=GetSystemMetrics(SM_XVIRTUALSCREEN),desktopY=GetSystemMetrics(SM_YVIRTUALSCREEN);
 int x=desktopX+(GetSystemMetrics(SM_CXVIRTUALSCREEN)-W)/2;
 int y=desktopY+(GetSystemMetrics(SM_CYVIRTUALSCREEN)-H)/2;
 if(seen&&state.active&&lastPid>0&&lastPid<=0xffffffffULL){
  GameArea area{DWORD(lastPid)};EnumWindows(findGame,reinterpret_cast<LPARAM>(&area));
  if(area.best){int gw=area.rect.right-area.rect.left,gh=area.rect.bottom-area.rect.top;
   if(state.anchored){x=area.rect.left+int(state.screenX*gw)-W/2;
      y=area.rect.top+int(state.screenY*gh)-55;}
   else{x=area.rect.left+(gw-W)/2;y=area.rect.top+(gh-H)/2;}
  }
 }
 SetWindowPos(window,HWND_TOPMOST,x,y,W,H,SWP_NOACTIVATE|SWP_NOOWNERZORDER);
}
void updateTray(){NOTIFYICONDATAW nd{};nd.cbSize=sizeof nd;nd.hWnd=window;nd.uID=1;nd.uFlags=NIF_ICON|NIF_MESSAGE|NIF_TIP;nd.uCallbackMessage=TRAY;
 nd.hIcon=LoadIconW(nullptr,IDI_APPLICATION);lstrcpynW(nd.szTip,seen?L"SVBK Overlay":L"SVBK Overlay waiting for game",128);Shell_NotifyIconW(NIM_ADD,&nd);
 nd.uVersion=NOTIFYICON_VERSION_4;Shell_NotifyIconW(NIM_SETVERSION,&nd);
 }
void toggle(){visible=!visible;ShowWindow(window,visible?SW_SHOWNOACTIVATE:SW_HIDE);}
void closePreviousOverlay(){
 HWND older=FindWindowW(L"SVBKPortableOverlay",L"SVBK Overlay");if(!older)return;
 DWORD pid=0;GetWindowThreadProcessId(older,&pid);if(!pid||pid==GetCurrentProcessId())return;
 HANDLE process=OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION,FALSE,pid);if(!process)return;
 std::array<wchar_t,32768> exe{};DWORD length=DWORD(exe.size());
 bool owned=QueryFullProcessImageNameW(process,0,exe.data(),&length)!=FALSE;
 CloseHandle(process);
 if(!owned)return;
 std::wstring path(exe.data(),length);
 if(path.find(L"\\SVBK-Overlay\\")!=std::wstring::npos&&
    path.ends_with(L"\\SVBK-Overlay-Windows-x64.exe"))PostMessageW(older,WM_CLOSE,0,0);
}
void render(){auto now=std::chrono::steady_clock::now();double seconds=std::chrono::duration<double>(now-activated).count();renderer.frame(assets,state,seconds);
 if(!bits)return;std::memcpy(bits,renderer.pixels.data(),W*H*4);
 POINT origin{0,0};SIZE size{W,H};POINT pos{};RECT r{};GetWindowRect(window,&r);pos={r.left,r.top};
 BLENDFUNCTION blend{AC_SRC_OVER,0,255,AC_SRC_ALPHA};HDC screen=GetDC(nullptr);BOOL ok=UpdateLayeredWindow(window,screen,&pos,&size,memory,&origin,0,&blend,ULW_ALPHA);
 if(!ok&&!layerWarned){diagnostic(L"UpdateLayeredWindow failed");layerWarned=true;}ReleaseDC(nullptr,screen);}
LRESULT CALLBACK proc(HWND hwnd,UINT msg,WPARAM wp,LPARAM lp){switch(msg){
 case WM_CREATE:{window=hwnd;HDC dc=GetDC(hwnd);memory=CreateCompatibleDC(dc);BITMAPINFO info{};info.bmiHeader.biSize=sizeof(BITMAPINFOHEADER);info.bmiHeader.biWidth=W;info.bmiHeader.biHeight=-H;
 info.bmiHeader.biPlanes=1;info.bmiHeader.biBitCount=32;info.bmiHeader.biCompression=BI_RGB;bmp=CreateDIBSection(dc,&info,DIB_RGB_COLORS,&bits,nullptr,0);ReleaseDC(hwnd,dc);
 if(!bmp||!memory){diagnostic(L"DIB or memory DC creation failed");return -1;}SelectObject(memory,bmp);SetTimer(hwnd,1,16,nullptr);updateTray();
 RegisterHotKey(hwnd,HIDE_KEY,MOD_CONTROL|MOD_ALT,0x48);RegisterHotKey(hwnd,QUIT_KEY,MOD_CONTROL|MOD_ALT,0x51);return 0;}
 case WM_TIMER:if(std::chrono::steady_clock::now()-lastPosition>=std::chrono::milliseconds(50)){positionOverlay();lastPosition=std::chrono::steady_clock::now();}if(!demo&&std::chrono::steady_clock::now()-lastRead>=std::chrono::milliseconds(50)){readState();lastRead=std::chrono::steady_clock::now();}if(!demo&&std::chrono::steady_clock::now()-lastLogRead>=std::chrono::milliseconds(250)){readWorldLog();lastLogRead=std::chrono::steady_clock::now();}if(std::chrono::steady_clock::now()-lastHeartbeat>=std::chrono::milliseconds(500)){writeHeartbeat();lastHeartbeat=std::chrono::steady_clock::now();}updateAudio();if(visible)render();return 0;
 case WM_HOTKEY:if(wp==HIDE_KEY)toggle();if(wp==QUIT_KEY)DestroyWindow(hwnd);return 0;
 case TRAY:if(LOWORD(lp)==WM_RBUTTONUP||LOWORD(lp)==WM_CONTEXTMENU){POINT p;GetCursorPos(&p);HMENU m=CreatePopupMenu();AppendMenuW(m,MF_STRING,SHOW,visible?L"Hide / Ẩn":L"Show / Hiện");AppendMenuW(m,MF_STRING,QUIT,L"Exit / Thoát");SetForegroundWindow(hwnd);TrackPopupMenu(m,TPM_RIGHTBUTTON,p.x,p.y,0,hwnd,nullptr);DestroyMenu(m);return 0;}
 if(LOWORD(lp)==WM_LBUTTONDBLCLK){toggle();return 0;}return 0;
 case WM_COMMAND:if(LOWORD(wp)==SHOW)toggle();if(LOWORD(wp)==QUIT)DestroyWindow(hwnd);return 0;
 case WM_DESTROY:{PlaySoundW(nullptr,nullptr,0);KillTimer(hwnd,1);UnregisterHotKey(hwnd,HIDE_KEY);UnregisterHotKey(hwnd,QUIT_KEY);NOTIFYICONDATAW nd{};nd.cbSize=sizeof nd;nd.hWnd=hwnd;nd.uID=1;Shell_NotifyIconW(NIM_DELETE,&nd);if(memory)DeleteDC(memory);if(bmp)DeleteObject(bmp);PostQuitMessage(0);return 0;}
 }return DefWindowProcW(hwnd,msg,wp,lp);}
}
int WINAPI wWinMain(HINSTANCE h,HINSTANCE,LPWSTR args,int){
 HANDLE single=CreateMutexW(nullptr,TRUE,L"Local\\SVBKOverlay-1.1.7");
 if(single&&GetLastError()==ERROR_ALREADY_EXISTS){CloseHandle(single);return 0;}
 closePreviousOverlay();
 diagnostic(L"EXE entered wWinMain");std::wstring cmd=args?args:L"";demo=cmd.find(L"--demo")!=std::wstring::npos;
 std::string error;std::string path=narrow(sibling(L"svbk-assets.bin"));if(!assets.load(path,error)){std::wstring wide(error.begin(),error.end());diagnostic(L"asset pack failed to load");MessageBoxW(nullptr,wide.c_str(),L"SVBK Overlay",MB_OK|MB_ICONERROR);return 2;}
 if(cmd.find(L"--self-test")!=std::wstring::npos){State sample;sample.active=true;renderer.frame(assets,sample,2);return renderer.visible()>1000?0:3;}
 if(demo)state.active=true;
 WNDCLASSEXW cls{};cls.cbSize=sizeof cls;cls.hInstance=h;cls.lpfnWndProc=proc;cls.lpszClassName=L"SVBKPortableOverlay";cls.hIcon=LoadIconW(nullptr,IDI_APPLICATION);
 if(!RegisterClassExW(&cls))return 4;
 int x=GetSystemMetrics(SM_XVIRTUALSCREEN)+(GetSystemMetrics(SM_CXVIRTUALSCREEN)-W)/2;
 int y=GetSystemMetrics(SM_YVIRTUALSCREEN)+(GetSystemMetrics(SM_CYVIRTUALSCREEN)-H)/2;
 window=CreateWindowExW(WS_EX_LAYERED|WS_EX_TOOLWINDOW|WS_EX_NOACTIVATE|WS_EX_TOPMOST|WS_EX_TRANSPARENT,cls.lpszClassName,L"SVBK Overlay",WS_POPUP,x,y,W,H,nullptr,nullptr,h,nullptr);
 if(!window){diagnostic(L"CreateWindowEx failed");return 5;}diagnostic(L"window created; awaiting summon");ShowWindow(window,SW_SHOWNOACTIVATE);MSG msg;while(GetMessageW(&msg,nullptr,0,0)>0){TranslateMessage(&msg);DispatchMessageW(&msg);}if(single)CloseHandle(single);diagnostic(L"window exited");return int(msg.wParam);}
