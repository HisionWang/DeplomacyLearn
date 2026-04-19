// mytop.scala
package mytop

import chisel3._
import device._
import chisel3.util._
import org.chipsalliance.cde.config.Parameters
import freechips.rocketchip.diplomacy._
import freechips.rocketchip.amba.axi4._
import freechips.rocketchip.util._
import _root_.circt.stage.ChiselStage
import chisel3.experimental.BundleLiterals.AddBundleLiteralConstructor
import chisel3.Data.DataEquality

// 简化的AXI4DCache，不暴露IO
class AXI4DCache(params: AXI4MasterParameters)(implicit p: Parameters) extends LazyModule {

  val node = AXI4MasterNode(Seq(AXI4MasterPortParameters(Seq(params))))
  
  override lazy val module = new LazyModuleImp(this) {
    val (axi_bundle, _) = node.out.head
    
    // 内部逻辑，不暴露IO
    val req_counter = RegInit(0.U(32.W))
    
    // 生成测试流量
    val test_enable = RegInit(true.B)
    val test_addr = RegInit(0x80000000L.U(64.W))
    
    when(test_enable) {
      req_counter := req_counter + 1.U
      
      // 每100周期发起一次读请求
      val do_request = (req_counter % 100.U === 0.U)
      
      axi_bundle.ar.valid := do_request
      axi_bundle.ar.bits.addr := test_addr + (req_counter << 6)
      axi_bundle.ar.bits.id := req_counter(7, 0)
      axi_bundle.ar.bits.size := 6.U  // 64 bytes
      axi_bundle.ar.bits.len := 0.U
      axi_bundle.ar.bits.burst := 1.U
      
      axi_bundle.r.ready := true.B
      
      printf(p"DCache[${req_counter}]: AR valid=${do_request}, addr=0x${Hexadecimal(axi_bundle.ar.bits.addr)}\n")
    }.otherwise {
      axi_bundle.ar.valid := false.B
      axi_bundle.ar.bits.addr := 0.U
      axi_bundle.ar.bits.id := 0.U
      axi_bundle.r.ready := false.B
    }
    
    // 其他通道简单处理
    axi_bundle.aw.valid := false.B
    axi_bundle.w.valid := false.B
    axi_bundle.b.ready := true.B
    dontTouch(axi_bundle)
  }
}

// 顶层系统
class TwoToOneXbarSystem(implicit p: Parameters) extends LazyModule {
  val dmac = LazyModule(new AXI4DMAC(Seq(AddressSet(0x40000000L, 0xfff))))
  //sval dcache = LazyModule(new AXI4DMAC(Seq(AddressSet(0x10000000L, 0x000))))
  val dummyMaster = AXI4MasterNode(Seq(AXI4MasterPortParameters(
    Seq(AXI4MasterParameters(
      name = "dummy",
      id = IdRange(0, 1)
    ))
  )))
  dmac.node := dummyMaster
  val dcache = LazyModule(new AXI4DCache(AXI4MasterParameters(
    name = "dcache_master",
    id = IdRange(0, 256),  // 256 IDs for DCache
    aligned = true
  )))
  
  val memory = LazyModule(new AXI4Memory(
    address = Seq(AddressSet(0x80000000L, 0x0fffffffL)),
    size = 0x10000000L,
    executable = true,
    beatBytes = 8
  ))
  val xbar = AXI4Xbar()

  xbar        := dmac.masterNode  
  xbar        := dcache.node      
  memory.node := xbar             
  
  lazy val module = new LazyModuleImp(this) {
    val io = IO(new Bundle {
      val dma_cfg_wen = Input(Bool())
      val dma_cfg_addr = Input(UInt(12.W))
      val dma_cfg_wdata = Input(UInt(64.W))
      val dma_cfg_ren = Input(Bool())
      val dma_cfg_rdata = Output(UInt(64.W))
      val dma_start = Input(Bool())
      val dma_src_addr = Input(UInt(64.W))
      val dma_dst_addr = Input(UInt(64.W))
      
      val system_reset = Input(Bool())
    })
    
    // 内部寄存器
    val cycle_counter = RegInit(0.U(64.W))
    cycle_counter := cycle_counter + 1.U

    val (dummy_bundle, _) = dummyMaster.out.head
  
    // 不发起任何请求
    dummy_bundle.aw.valid := false.B
    dummy_bundle.w.valid := false.B
    dummy_bundle.ar.valid := false.B
    dummy_bundle.r.ready := true.B
    dummy_bundle.b.ready := true.B
    
    // 简化调试输出
    printf(p"Cycle ${cycle_counter}: ")
    when(io.dma_start) {
      printf(p"DMA Start: src=0x${Hexadecimal(io.dma_src_addr)}, dst=0x${Hexadecimal(io.dma_dst_addr)}\n")
    }
    
    when(io.dma_cfg_wen) {
      printf(p"DMA Config Write: addr=0x${Hexadecimal(io.dma_cfg_addr)}, data=0x${Hexadecimal(io.dma_cfg_wdata)}\n")
    }
    
    when(io.dma_cfg_ren) {
      printf(p"DMA Config Read: addr=0x${Hexadecimal(io.dma_cfg_addr)}\n")
    }
    
    // DMA配置接口占位符
    io.dma_cfg_rdata := 0.U
    
    // 系统状态
    printf(p"System Status: DMAC connected, DCache active, Memory ready\n")
  }
}
import java.io._
import java.nio.file._
object TOP extends App {
  println("Generating 2-to-1 Xbar system...")
  println("=" * 60)
  println("System Architecture:")
  println("  DMAC   -> AXI4Xbar -> Memory")
  println("  DCache -> AXI4Xbar -> Memory")
  println("=" * 60)
  
  implicit val p: Parameters = Parameters.empty
  val system = LazyModule(new TwoToOneXbarSystem)
  
  // 生成Verilog代码
  val verilog = ChiselStage.emitSystemVerilog(
    system.module,
    firtoolOpts = Array("-disable-all-randomization", "-strip-debug-info","--split-verilog", "-o=./build/rtl")
  )
  
  // 保存到文件
  val outputDir = "./build/rtl"
  val outputFile = s"$outputDir/TwoToOneXbarSystem.v"
  
  // 确保目录存在
  Files.createDirectories(Paths.get(outputDir))
  
  // 写入文件
  val pw = new PrintWriter(new File(outputFile))
  pw.write(verilog)
  pw.close()
  
  println(s"\nVerilog code has been saved to: $outputFile")
  println(s"File size: ${verilog.length} characters")
  println("=" * 60)


}