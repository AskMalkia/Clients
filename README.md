# Ask Malkia

> AI powered generational wealth

Generational wealth for common folk powered by a system1 classifier.

You can find pre-release APKs at the [releases page](https://github.com/AskMalkia/Clients/releases)

## Gotchas

1. Project is localhost only powered by surfpool because demo software on real stocks can make people lose money
2. Devnet and Testnet don't have the programs to trade the xStocks, only mainnet hence using surfpool to fetch the programs
3. surfpool takes some time to catch up depending on your internet connection so if some connections time out or return a custom program error, know surfpool is still loading so hit the `retry` button after about a minute
4. If not using a VM remember to expose your localhost surfpool across your LAN, maybe port forwarding.

## Running the project

1. [Install rust](https://rust-lang.org/tools/install/)

2. [Install cargo make for automated build and bundling of shared libraries](https://sagiegurari.github.io/cargo-make/#installation)

3. Install rust targets for android (Seeker is android based)
   ```sh
   rustup target add \
       aarch64-linux-android \
       armv7-linux-androideabi \
       x86_64-linux-android \
       i686-linux-android
   ```

4. Install cargo ndk
   ```sh
   # If you have cargo binstall installed
   cargo binstall cargo-ndk
   
   # Else run
   cargo install cargo-ndk
   ```

   

5. Install android studio and an emulator from android studio

6. Install the Android SDK and NDK from android studio and install in default path so cargo-ndk finds the files automatically. `$HOME/Android/sdk` is the default if installed using android studio

7. Run `cargo make` and it will automatically build the android shared libraries, generate the FFI files and copy them to the correct folders

8. [Install docker](https://docs.docker.com/engine/install/)

9. Install surfpool
   ```sh
   docker pull surfpool/surfpool:latest
   ```

10. Run surfpool
    ```sh
    docker run --rm -p 8899:8899 -p 8900:8900 -p 18488:18488 surfpool/surfpool
    ```

11. Pre-populate your account with SOL and USDC using airdrops within surfpool
    ```sh
    curl -s localhost:8899 -H 'Content-Type: application/json' -d '{"jsonrpc":"2.0","id":1,"method":"requestAirdrop","params":["wallet-address",2000000000]}' 
    
    curl -s localhost:8899 -H 'Content-Type: application/json' -d '{"jsonrpc":"2.0","id":1,"method":"surfnet_setTokenAccount","params":["address","EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",{"amount":1000000000}]}' 
    ```

12. Run the jetpack compose project from android studio

13. Sign In With Solana in order to pass the wallet address to the program



## LICENSE

Code is licensed under [AGPL-v3](https://www.gnu.org/licenses/agpl-3.0.html)